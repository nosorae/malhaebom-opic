#!/usr/bin/env python3
"""VRM 0.x 파일을 이 앱이 읽는 VRM 1.0 으로 바꾸고 머리를 실버 라벤더로 칠한다.

쓰는 법: python3 scripts/avatar/vrm0_to_vrm1.py 원본.vrm 결과.vrm

- 좌표: VRM 0.x 는 -Z 를, 1.0 은 +Z 를 본다. Y 축으로 180도 돌린다(x, z 부호를 바꾼다)
- 표정, 사람 뼈, 시선, springBone, MToon 값을 1.0 확장(VRMC_vrm, VRMC_springBone, VRMC_materials_mtoon)으로 옮긴다
- 변환 규칙은 pixiv/three-vrm 의 VRM 0.x 호환 코드(MIT)를 따른다
- ponytail: Pillow 가 필요하다(눈동자 텍스처를 회색으로 바꿀 때만). 림 라이트, matcap, 재질 색 표정은 옮기지 않는다. 앱이 쓰지 않는다
"""

import io
import json
import struct
import sys

from PIL import Image

# 6번 캐릭터(실버 라벤더) 색. sRGB 값이고 넣을 때 선형으로 바꾼다.
HAIR = (0.82, 0.80, 0.90)
HAIR_FRONT = (0.89, 0.88, 0.95)
HAIR_SHADE = (0.64, 0.62, 0.74)
BROW = (0.50, 0.47, 0.58)

V0_TO_V1_EXPRESSION = {
    "a": "aa", "i": "ih", "u": "ou", "e": "ee", "o": "oh",
    "blink": "blink", "blink_l": "blinkLeft", "blink_r": "blinkRight",
    "joy": "happy", "angry": "angry", "sorrow": "sad", "fun": "relaxed", "neutral": "neutral",
    "lookup": "lookUp", "lookdown": "lookDown", "lookleft": "lookLeft", "lookright": "lookRight",
}
V0_TO_V1_BONE = {
    "leftThumbProximal": "leftThumbMetacarpal", "leftThumbIntermediate": "leftThumbProximal",
    "rightThumbProximal": "rightThumbMetacarpal", "rightThumbIntermediate": "rightThumbProximal",
}
FLOAT = 5126


def linear(c):
    """three-vrm 의 gammaEOTF 와 같다."""
    return c ** 2.2


def read_glb(path):
    with open(path, "rb") as f:
        data = f.read()
    n = struct.unpack_from("<I", data, 12)[0]
    j = json.loads(data[20 : 20 + n])
    bn = struct.unpack_from("<I", data, 20 + n)[0]
    binary = data[28 + n : 28 + n + bn]
    views = [bytearray(binary[v.get("byteOffset", 0) : v.get("byteOffset", 0) + v["byteLength"]]) for v in j["bufferViews"]]
    return j, views


def write_glb(path, j, views):
    out = bytearray()
    for v, data in zip(j["bufferViews"], views):
        out += b"\0" * (-len(out) % 4)
        v["byteOffset"] = len(out)
        v["byteLength"] = len(data)
        v["buffer"] = 0
        out += data
    out += b"\0" * (-len(out) % 4)
    j["buffers"] = [{"byteLength": len(out)}]
    text = json.dumps(j, ensure_ascii=False, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, 28 + len(text) + len(out)))
        f.write(struct.pack("<I4s", len(text), b"JSON") + text)
        f.write(struct.pack("<I4s", len(out), b"BIN\0") + out)


def flip_accessor(j, views, index, matrix=False):
    """정점 x, z 부호를 바꾼다. 행렬이면 S M S (S = diag(-1, 1, -1, 1))."""
    a = j["accessors"][index]
    assert a["componentType"] == FLOAT and "sparse" not in a, a
    width = {"VEC3": 3, "VEC4": 4, "MAT4": 16}[a["type"]]
    view = views[a["bufferView"]]
    stride = j["bufferViews"][a["bufferView"]].get("byteStride", width * 4)
    sign = (-1, 1, -1, 1)
    for i in range(a["count"]):
        base = a.get("byteOffset", 0) + i * stride
        vals = list(struct.unpack_from(f"<{width}f", view, base))
        if matrix:
            vals = [v * sign[k % 4] * sign[k // 4] for k, v in enumerate(vals)]
        else:
            vals[0], vals[2] = -vals[0], -vals[2]
        struct.pack_into(f"<{width}f", view, base, *vals)
    if not matrix and "min" in a:
        lo, hi = a["min"], a["max"]
        a["min"] = [-hi[0], lo[1], -hi[2]] + lo[3:]
        a["max"] = [-lo[0], hi[1], -lo[2]] + hi[3:]


def flip_geometry(j, views):
    done = set()
    for mesh in j["meshes"]:
        for p in mesh["primitives"]:
            for attrs in [p["attributes"]] + p.get("targets", []):
                for key in ("POSITION", "NORMAL", "TANGENT"):
                    if key in attrs and attrs[key] not in done:
                        done.add(attrs[key])
                        flip_accessor(j, views, attrs[key])
    for skin in j.get("skins", []):
        if "inverseBindMatrices" in skin and skin["inverseBindMatrices"] not in done:
            done.add(skin["inverseBindMatrices"])
            flip_accessor(j, views, skin["inverseBindMatrices"], matrix=True)
    for node in j["nodes"]:
        if "translation" in node:
            x, y, z = node["translation"]
            node["translation"] = [-x, y, -z]
        if "rotation" in node:
            x, y, z, w = node["rotation"]
            node["rotation"] = [-x, y, -z, w]
        assert "matrix" not in node, node["name"]


def mesh_nodes(j):
    nodes = {}
    for i, n in enumerate(j["nodes"]):
        if "mesh" in n:
            nodes.setdefault(n["mesh"], []).append(i)
    return nodes


# 아래 meta 는 원본이 이만큼 허락할 때만 맞다. 다른 모델을 넣으면 여기서 멈추고 조건을 새로 옮긴다
PERMISSIVE = {"allowedUserName": "Everyone", "commercialUssageName": "Allow"}
PERMISSIVE_TERMS = ("redistribution=allow", "modification=allow", "credit=unnecessary", "corporate_commercial_use=allow")


def vrm_extension(j, v0):
    meta = v0["meta"]
    assert all(meta.get(k) == v for k, v in PERMISSIVE.items()), "원본 이용 조건이 이 스크립트가 적는 1.0 meta 보다 좁다"
    assert all(t in meta.get("otherLicenseUrl", "") for t in PERMISSIVE_TERMS), "원본이 재배포, 수정, 상업 이용을 허락하는지 알 수 없다"
    by_mesh = mesh_nodes(j)
    thumb = meta.get("texture", -1)
    bones = {}
    for b in v0["humanoid"]["humanBones"]:
        bones[V0_TO_V1_BONE.get(b["bone"], b["bone"])] = {"node": b["node"]}

    preset, custom = {}, {}
    for g in v0["blendShapeMaster"]["blendShapeGroups"]:
        name = V0_TO_V1_EXPRESSION.get(g["presetName"].lower())
        if name is None and g["name"].lower() == "surprised":
            name = "surprised"
        binds = [
            {"node": node, "index": b["index"], "weight": 0.01 * b.get("weight", 100)}
            for b in g.get("binds", [])
            for node in by_mesh.get(b["mesh"], [])
        ]
        expression = {"morphTargetBinds": binds, "isBinary": g.get("isBinary", False)}
        if name:
            preset[name] = expression
        else:
            custom[g["name"]] = expression

    fp = v0["firstPerson"]

    def range_map(curve):
        return {"inputMaxValue": curve["xRange"], "outputScale": curve["yRange"]}

    offset = fp.get("firstPersonBoneOffset", {"x": 0, "y": 0.06, "z": 0})
    return {
        "specVersion": "1.0",
        "meta": {
            "name": meta.get("title") or "VRM",
            "version": meta.get("version", ""),
            "authors": [meta.get("author") or "unknown"],
            "contactInformation": meta.get("contactInformation", ""),
            "references": [meta["reference"]] if meta.get("reference") else [],
            **({"thumbnailImage": j["textures"][thumb]["source"]} if thumb is not None and thumb >= 0 else {}),
            "licenseUrl": "https://vrm.dev/licenses/1.0/",
            "avatarPermission": "everyone",
            "allowExcessivelyViolentUsage": False,
            "allowExcessivelySexualUsage": False,
            "commercialUsage": "corporation",
            "allowPoliticalOrReligiousUsage": False,
            "allowAntisocialOrHateUsage": False,
            "creditNotation": "unnecessary",
            "allowRedistribution": True,
            "modification": "allowModificationRedistribution",
            "otherLicenseUrl": meta.get("otherLicenseUrl", ""),
        },
        "humanoid": {"humanBones": bones},
        "firstPerson": {
            "meshAnnotations": [
                {"node": node, "type": {"Auto": "auto", "Both": "both", "ThirdPersonOnly": "thirdPersonOnly", "FirstPersonOnly": "firstPersonOnly"}.get(m["firstPersonFlag"], "auto")}
                for m in fp.get("meshAnnotations", [])
                for node in by_mesh.get(m["mesh"], [])
            ]
        },
        "lookAt": {
            "offsetFromHeadBone": [-offset["x"], offset["y"], -offset["z"]],
            "type": "expression" if fp.get("lookAtTypeName") == "BlendShape" else "bone",
            "rangeMapHorizontalInner": range_map(fp["lookAtHorizontalInner"]),
            "rangeMapHorizontalOuter": range_map(fp["lookAtHorizontalOuter"]),
            "rangeMapVerticalDown": range_map(fp["lookAtVerticalDown"]),
            "rangeMapVerticalUp": range_map(fp["lookAtVerticalUp"]),
        },
        "expressions": {"preset": preset, "custom": custom},
    }


def chains(j, root):
    """첫째 자식을 따라 사슬 하나, 갈라지는 나머지 자식마다 사슬 하나. 노드는 한 사슬에만 든다."""
    out, starts = [], [root]
    while starts:
        chain, node = [], starts.pop()
        while node is not None:
            chain.append(node)
            children = j["nodes"][node].get("children", [])
            starts += children[1:]
            node = children[0] if children else None
        if len(chain) > 1:
            out.append(chain)
    return out


def spring_extension(j, v0):
    sa = v0["secondaryAnimation"]
    colliders, groups = [], []
    for g in sa.get("colliderGroups", []):
        ids = []
        for c in g["colliders"]:
            o = c.get("offset", {})
            # three-vrm: VRM 0.x 오프셋은 z 가 반대다. 그 뒤 180도 돌리므로 x 만 반대가 된다.
            ids.append(len(colliders))
            colliders.append({"node": g["node"], "shape": {"sphere": {"offset": [-o.get("x", 0), o.get("y", 0), o.get("z", 0)], "radius": c["radius"]}}})
        groups.append({"colliders": ids})
    springs = []
    for g in sa.get("boneGroups", []):
        d = g.get("gravityDir", {"x": 0, "y": -1, "z": 0})
        joint = {
            "hitRadius": g.get("hitRadius", 0.02),
            "stiffness": g.get("stiffiness", 1.0),
            "gravityPower": g.get("gravityPower", 0.0),
            "gravityDir": [-d["x"], d["y"], -d["z"]],
            "dragForce": g.get("dragForce", 0.4),
        }
        for root in g.get("bones", []):
            for chain in chains(j, root):
                springs.append({
                    "name": j["nodes"][root]["name"],
                    "joints": [{"node": n, **joint} for n in chain],
                    "colliderGroups": g.get("colliderGroups", []),
                })
    return {"specVersion": "1.0", "colliders": colliders, "colliderGroups": groups, "springs": springs}


def convert_materials(j, v0):
    for m, p in zip(j["materials"], v0["materialProperties"]):
        f, vec, kw = p.get("floatProperties", {}), p.get("vectorProperties", {}), p.get("keywordMap", {})
        tex = p.get("textureProperties", {})
        color = vec.get("_Color", [1, 1, 1, 1])
        shade = vec.get("_ShadeColor", [0.97, 0.81, 0.86, 1])
        if "HAIR" in m["name"]:
            color = list(HAIR_FRONT if m["name"].endswith("_01") else HAIR) + [color[3]]
            shade = list(HAIR_SHADE) + [1]
        elif "FaceBrow" in m["name"]:
            color = list(BROW) + [color[3]]
        m.setdefault("pbrMetallicRoughness", {})["baseColorFactor"] = [linear(c) for c in color[:3]] + [color[3]]
        m["alphaMode"] = "BLEND" if kw.get("_ALPHABLEND_ON") else "MASK" if kw.get("_ALPHATEST_ON") else "OPAQUE"
        if m["alphaMode"] == "MASK":
            m["alphaCutoff"] = f.get("_Cutoff", 0.5)
        else:
            m.pop("alphaCutoff", None)
        m["doubleSided"] = f.get("_CullMode", 2) == 0
        shift = f.get("_ShadeShift", 0.0)
        toony = f.get("_ShadeToony", 0.9)
        toony = toony + (1.0 - toony) * (0.5 + 0.5 * shift)
        mode = ["none", "worldCoordinates", "screenCoordinates"][int(f.get("_OutlineWidthMode", 0))]
        m.setdefault("extensions", {})["VRMC_materials_mtoon"] = {
            "specVersion": "1.0",
            "shadeColorFactor": [linear(c) for c in shade[:3]],
            "shadingToonyFactor": toony,
            "shadingShiftFactor": -shift - (1.0 - toony),
            "outlineWidthMode": mode,
            "outlineWidthFactor": 0.01 * f.get("_OutlineWidth", 0.0),
            "outlineColorFactor": [linear(c) for c in vec.get("_OutlineColor", [0, 0, 0, 1])[:3]],
            # 1.0 의 그늘 색은 shadeColorFactor * shadeMultiplyTexture 다. 텍스처가 없으면 단색이 되어 옷과 눈동자가 그늘 색 하나로 칠해진다
            **({"shadeMultiplyTexture": {"index": tex["_ShadeTexture"]}} if "_ShadeTexture" in tex else {}),
        }


def gray_textures(j, views):
    """눈동자, 눈가 덧칠(EyeExtra), 눈 하이라이트, 넥타이(Accessory)를 6번 기준 그림처럼 회색 계열로 바꾼다. 원본은 파란 눈, 주황 눈가와 하이라이트, 주황 넥타이다."""
    for m in j["materials"]:
        dark = {"EyeIris": 0.8, "EyeExtra": 1.0, "EyeHighlight": 1.3, "Accessory": 0.45}
        scale = next((v for k, v in dark.items() if k in m["name"]), None)
        if scale is None:
            continue
        image = j["images"][j["textures"][m["pbrMetallicRoughness"]["baseColorTexture"]["index"]]["source"]]
        src = Image.open(io.BytesIO(bytes(views[image["bufferView"]]))).convert("RGBA")
        r, g, b, a = src.split()
        lum = Image.merge("RGB", (r, g, b)).convert("L").point(lambda v: min(255, int(v * scale)))
        out = io.BytesIO()
        Image.merge("RGBA", (lum, lum, lum.point(lambda v: min(255, int(v * 1.06))), a)).save(out, "PNG")
        views[image["bufferView"]] = bytearray(out.getvalue())


def main(src, dst):
    j, views = read_glb(src)
    v0 = j["extensions"].pop("VRM")
    assert "nodes" in j and len({n["name"] for n in j["nodes"]}) == len(j["nodes"]), "노드 이름이 겹친다"
    flip_geometry(j, views)
    # 앱은 표정 모프 이름(Fcl_ALL_ 등)을 mesh.extras.targetNames 에서 찾는다. UniVRM 0.x 는 primitive 에 둔다
    for mesh in j["meshes"]:
        names = mesh["primitives"][0].get("extras", {}).get("targetNames")
        if names:
            mesh.setdefault("extras", {})["targetNames"] = names
    convert_materials(j, v0)
    gray_textures(j, views)
    j["extensions"]["VRMC_vrm"] = vrm_extension(j, v0)
    j["extensions"]["VRMC_springBone"] = spring_extension(j, v0)
    used = [e for e in j.get("extensionsUsed", []) if e != "VRM"]
    j["extensionsUsed"] = used + ["VRMC_vrm", "VRMC_springBone", "VRMC_materials_mtoon"]
    write_glb(dst, j, views)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
