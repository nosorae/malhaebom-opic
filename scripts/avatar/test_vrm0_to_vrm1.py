"""vrm0_to_vrm1.py 를 작은 VRM 0.x 로 검사한다. python3 -m unittest discover -s scripts/avatar"""

import json
import os
import struct
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(__file__))
import vrm0_to_vrm1 as conv  # noqa: E402

# 앱이 쓰는 표정 이름(AvatarDriver). 원본 VRoid 0.x 이름에서 모두 나와야 한다.
APP_EXPRESSIONS = {"aa", "ih", "ou", "ee", "oh", "blink", "happy", "relaxed", "surprised", "sad", "angry"}
V0_GROUPS = [("A", "a"), ("I", "i"), ("U", "u"), ("E", "e"), ("O", "o"), ("Blink", "blink"), ("Joy", "joy"),
             ("Fun", "fun"), ("Sorrow", "sorrow"), ("Angry", "angry"), ("Surprised", "unknown")]


def tiny_vrm0():
    """삼각형 하나, 뼈 넷(머리, 머리카락 사슬이 둘로 갈라짐), 표정 열한 개."""
    positions = struct.pack("<9f", 1, 0, 2, 0, 1, 0, -1, 0, 0)
    ibm = struct.pack("<16f", 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 3, 4, 5, 1)
    j = {
        "asset": {"version": "2.0"},
        "bufferViews": [{"buffer": 0, "byteLength": 36}, {"buffer": 0, "byteLength": 64}],
        "accessors": [
            {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3", "min": [-1, 0, 0], "max": [1, 1, 2]},
            {"bufferView": 1, "componentType": 5126, "count": 1, "type": "MAT4"},
        ],
        "meshes": [{"primitives": [{"attributes": {"POSITION": 0}, "material": 0, "extras": {"targetNames": ["Fcl_ALL_Joy"]}}]}],
        "skins": [{"joints": [1], "inverseBindMatrices": 1}],
        "materials": [{"name": "Hair_00_HAIR_01", "pbrMetallicRoughness": {"baseColorFactor": [1, 0, 0, 1]}}],
        "nodes": [
            {"name": "Face", "mesh": 0, "skin": 0},
            {"name": "head", "translation": [0.5, 1.5, 0.25], "children": [2]},
            {"name": "hair1", "translation": [0, 0.1, 0], "rotation": [0.1, 0.2, 0.3, 0.927], "children": [3, 4]},
            {"name": "hair2", "translation": [0, -0.1, 0]},
            {"name": "hair3", "translation": [0.1, -0.1, 0]},
        ],
        "extensionsUsed": ["VRM"],
        "extensions": {"VRM": {
            "meta": {"title": "t", "author": "a", "allowedUserName": "Everyone", "commercialUssageName": "Allow", "otherLicenseUrl": "https://hub.vroid.com/license?corporate_commercial_use=allow&credit=unnecessary&modification=allow&redistribution=allow"},
            "humanoid": {"humanBones": [{"bone": "head", "node": 1}, {"bone": "leftThumbProximal", "node": 2}]},
            "blendShapeMaster": {"blendShapeGroups": [
                {"name": n, "presetName": p, "binds": [{"mesh": 0, "index": 0, "weight": 100}]} for n, p in V0_GROUPS
            ]},
            "firstPerson": {"firstPersonBoneOffset": {"x": 0.01, "y": 0.06, "z": 0.02}, "lookAtTypeName": "Bone", **{
                k: {"xRange": 90, "yRange": 10} for k in
                ("lookAtHorizontalInner", "lookAtHorizontalOuter", "lookAtVerticalDown", "lookAtVerticalUp")}},
            "secondaryAnimation": {
                "boneGroups": [{"stiffiness": 0.4, "gravityPower": 0, "gravityDir": {"x": 0, "y": -1, "z": 0},
                                "dragForce": 0.4, "hitRadius": 0.02, "bones": [2], "colliderGroups": [0]}],
                "colliderGroups": [{"node": 1, "colliders": [{"offset": {"x": 0.1, "y": 0.2, "z": 0.3}, "radius": 0.1}]}],
            },
            "materialProperties": [{
                "floatProperties": {"_ShadeToony": 0.0, "_ShadeShift": -0.3, "_OutlineWidth": 0.172, "_OutlineWidthMode": 1, "_CullMode": 0},
                "vectorProperties": {"_Color": [1, 0, 0, 1], "_ShadeColor": [0.2, 0.2, 0.5, 1]},
                "keywordMap": {"_ALPHATEST_ON": True},
                "textureProperties": {"_MainTex": 0, "_ShadeTexture": 0},
            }],
        }},
    }
    return j, [bytearray(positions), bytearray(ibm)]


class ConvertTest(unittest.TestCase):
    def convert(self, edit=None):
        j, views = tiny_vrm0()
        if edit:
            edit(j)
        with tempfile.TemporaryDirectory() as d:
            src, dst = os.path.join(d, "a.vrm"), os.path.join(d, "b.vrm")
            conv.write_glb(src, j, views)
            conv.main(src, dst)
            return conv.read_glb(dst)

    def test_every_app_expression_maps(self):
        j, _ = self.convert()
        preset = j["extensions"]["VRMC_vrm"]["expressions"]["preset"]
        self.assertLessEqual(APP_EXPRESSIONS, set(preset))
        self.assertEqual(preset["aa"]["morphTargetBinds"], [{"node": 0, "index": 0, "weight": 1.0}])

    def test_turns_model_to_face_plus_z(self):
        j, views = self.convert()
        self.assertEqual(list(struct.unpack("<9f", views[0])), [-1, 0, -2, 0, 1, 0, 1, 0, 0])
        self.assertEqual(j["accessors"][0]["min"], [-1, 0, -2])
        self.assertEqual(j["accessors"][0]["max"], [1, 1, 0])
        self.assertEqual(struct.unpack("<16f", views[1])[12:15], (-3, 4, -5))
        self.assertEqual(j["nodes"][1]["translation"], [-0.5, 1.5, -0.25])
        self.assertEqual(j["nodes"][2]["rotation"], [-0.1, 0.2, -0.3, 0.927])

    def test_branching_hair_becomes_two_chains(self):
        j, _ = self.convert()
        springs = j["extensions"]["VRMC_springBone"]["springs"]
        self.assertEqual(sorted([s["node"] for s in sp["joints"]] for sp in springs), [[2, 3]])
        self.assertEqual(springs[0]["joints"][0]["stiffness"], 0.4)
        collider = j["extensions"]["VRMC_springBone"]["colliders"][0]["shape"]["sphere"]
        self.assertEqual(collider["offset"], [-0.1, 0.2, 0.3])

    def test_mtoon_and_hair_color(self):
        j, _ = self.convert()
        m = j["materials"][0]
        self.assertEqual(m["alphaMode"], "MASK")
        self.assertTrue(m["doubleSided"])
        mtoon = m["extensions"]["VRMC_materials_mtoon"]
        self.assertAlmostEqual(mtoon["shadingToonyFactor"], 0.35)
        self.assertAlmostEqual(mtoon["shadingShiftFactor"], 0.3 - 0.65)
        self.assertAlmostEqual(mtoon["outlineWidthFactor"], 0.00172)
        self.assertEqual(mtoon["shadeMultiplyTexture"], {"index": 0})
        self.assertAlmostEqual(m["pbrMetallicRoughness"]["baseColorFactor"][0], conv.linear(conv.HAIR_FRONT[0]))

    def test_humanoid_and_meta(self):
        j, _ = self.convert()
        vrm = j["extensions"]["VRMC_vrm"]
        self.assertEqual(vrm["humanoid"]["humanBones"]["leftThumbMetacarpal"], {"node": 2})
        self.assertTrue(vrm["meta"]["allowRedistribution"])
        self.assertNotIn("VRM", j["extensions"])
        self.assertEqual(j["meshes"][0]["extras"]["targetNames"], ["Fcl_ALL_Joy"])


    def test_refuses_model_without_redistribution(self):
        def no_redistribution(j):
            meta = j["extensions"]["VRM"]["meta"]
            meta["otherLicenseUrl"] = meta["otherLicenseUrl"].replace("redistribution=allow", "redistribution=disallow")

        with self.assertRaises(AssertionError):
            self.convert(no_redistribution)


if __name__ == "__main__":
    unittest.main()
