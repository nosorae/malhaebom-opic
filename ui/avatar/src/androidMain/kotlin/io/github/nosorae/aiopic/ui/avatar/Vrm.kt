package io.github.nosorae.aiopic.ui.avatar

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 표정 하나가 움직이는 모프 하나. 노드는 이름으로 들고 있다가 gltfio 엔티티로 바꾼다. */
internal class MorphBind(
    val node: String,
    val index: Int,
    val weight: Float,
)

/** VRM 1.0 의 VRMC_vrm 에서 렌더러가 쓰는 것만 읽는다. */
internal class VrmInfo(
    val expressions: Map<String, List<MorphBind>>,
    val bones: Map<String, String>,
    val lookAtBone: Boolean,
    /** 시선 1(끝까지)일 때 눈 뼈를 돌릴 각도. rangeMap 의 outputScale 이다. */
    val lookDegrees: Float,
    /** aim 제약을 받는 노드. 대상 노드 이름 -> 그 노드를 바라보는 노드 이름들. 옷 소매가 팔을 따라오게 한다. */
    val aims: Map<String, List<String>>,
    /**
     * 말하는 중에 쓸 감정 표정. VRoid 모델의 감정 표정(Fcl_ALL_Joy 등)은 입까지 바꿔서 립싱크를 덮는다.
     * 같은 이름의 눈(Fcl_EYE_)과 눈썹(Fcl_BRW_) 모프만 골라 둔다. 없으면 비어 있다.
     */
    val upperFace: Map<String, List<MorphBind>>,
    /** 재질 이름 -> MToon 값. */
    val toon: Map<String, Toon>,
    val springs: List<Spring>,
)

/** VRMC_materials_mtoon 에서 쓰는 것. 색은 선형이다. 외곽선 두께는 m 단위이고 없으면 0 이다. */
internal class Toon(
    val shade: FloatArray,
    val toony: Float,
    val shift: Float,
    val outlineWidth: Float,
    val outlineColor: FloatArray,
)

/** springBone 사슬 하나. 마디는 뿌리부터 끝까지 순서대로다. */
internal class Spring(
    val joints: List<SpringJointInfo>,
    val colliders: List<SpringColliderInfo>,
)

internal class SpringJointInfo(
    val node: String,
    val stiffness: Float,
    val drag: Float,
    val gravity: Float,
    val gravityDir: Vec3,
    val hitRadius: Float,
)

/** 노드 로컬 공간의 구, [tail] 이 있으면 캡슐. */
internal class SpringColliderInfo(
    val node: String,
    val offset: Vec3,
    val radius: Float,
    val tail: Vec3?,
)

/** glb 첫 청크(JSON)만 읽는다. 바이너리 청크는 gltfio 가 읽는다. */
internal fun readVrm(glb: ByteBuffer): VrmInfo {
    val b = glb.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    val length = b.getInt(12)
    val bytes = ByteArray(length)
    b.position(20)
    b.get(bytes)
    val json = JSONObject(String(bytes, Charsets.UTF_8))
    val nodes = json.getJSONArray("nodes")

    fun name(i: Int) = nodes.getJSONObject(i).getString("name")
    val vrm = json.getJSONObject("extensions").getJSONObject("VRMC_vrm")

    val preset = vrm.getJSONObject("expressions").getJSONObject("preset")
    val expressions =
        preset.keys().asSequence().associateWith { key ->
            val binds = preset.getJSONObject(key).optJSONArray("morphTargetBinds")
            List(binds?.length() ?: 0) {
                val o = binds!!.getJSONObject(it)
                MorphBind(name(o.getInt("node")), o.getInt("index"), o.getDouble("weight").toFloat())
            }
        }

    val human = vrm.getJSONObject("humanoid").getJSONObject("humanBones")
    val bones = human.keys().asSequence().associateWith { name(human.getJSONObject(it).getInt("node")) }

    val lookAt = vrm.optJSONObject("lookAt")
    val scale =
        lookAt
            ?.optJSONObject("rangeMapHorizontalOuter")
            ?.optDouble("outputScale", 10.0)
            ?.toFloat() ?: 10f
    val aims =
        (0 until nodes.length())
            .mapNotNull { i ->
                val aim =
                    nodes
                        .getJSONObject(i)
                        .optJSONObject("extensions")
                        ?.optJSONObject("VRMC_node_constraint")
                        ?.optJSONObject("constraint")
                        ?.optJSONObject("aim") ?: return@mapNotNull null
                name(aim.getInt("source")) to name(i)
            }.groupBy({ it.first }, { it.second })
    val meshes = json.getJSONArray("meshes")

    fun targetNames(node: String): List<String> {
        val i = (0 until nodes.length()).first { name(it) == node }
        val mesh = meshes.getJSONObject(nodes.getJSONObject(i).optInt("mesh", -1).takeIf { it >= 0 } ?: return emptyList())
        val names = mesh.optJSONObject("extras")?.optJSONArray("targetNames") ?: return emptyList()
        return List(names.length()) { names.getString(it) }
    }
    val upperFace =
        expressions.mapValues { (_, binds) ->
            binds.flatMap { b ->
                val names = targetNames(b.node)
                val all = names.getOrNull(b.index) ?: return@flatMap emptyList()
                if ("_ALL_" !in all) return@flatMap emptyList()
                listOf("_EYE_", "_BRW_").mapNotNull { part ->
                    names.indexOf(all.replace("_ALL_", part)).takeIf { it >= 0 }?.let { MorphBind(b.node, it, b.weight) }
                }
            }
        }
    return VrmInfo(expressions, bones, lookAt?.optString("type") != "expression", scale, aims, upperFace, toon(json), springs(json, ::name))
}

private fun JSONArray?.floats(vararg default: Float) = if (this == null) default else FloatArray(length()) { getDouble(it).toFloat() }

private fun JSONArray?.vec3(default: Vec3) = this?.let { Vec3(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), it.getDouble(2).toFloat()) } ?: default

private fun toon(json: JSONObject): Map<String, Toon> {
    val materials = json.optJSONArray("materials") ?: return emptyMap()
    return (0 until materials.length()).mapNotNull { i ->
        val m = materials.getJSONObject(i)
        val t = m.optJSONObject("extensions")?.optJSONObject("VRMC_materials_mtoon") ?: return@mapNotNull null
        // ponytail: shadeMultiplyTexture 는 읽지 않고 기본색 텍스처에 shadeColor 를 곱한다. 지금 모델은 둘이 같은 텍스처다.
        // 화면 단위 두께(screenCoordinates)는 다루지 않는다. 지금 모델은 모두 worldCoordinates 다.
        val width = if (t.optString("outlineWidthMode") == "worldCoordinates") t.optDouble("outlineWidthFactor", 0.0).toFloat() else 0f
        m.getString("name") to
            Toon(
                t.optJSONArray("shadeColorFactor").floats(1f, 1f, 1f),
                t.optDouble("shadingToonyFactor", 0.9).toFloat(),
                t.optDouble("shadingShiftFactor", 0.0).toFloat(),
                width,
                t.optJSONArray("outlineColorFactor").floats(0f, 0f, 0f),
            )
    }.toMap()
}

private fun springs(
    json: JSONObject,
    name: (Int) -> String,
): List<Spring> {
    val spring = json.optJSONObject("extensions")?.optJSONObject("VRMC_springBone") ?: return emptyList()
    val colliders =
        spring.optJSONArray("colliders").let { a ->
            // 구 와 캡슐이 아닌 확장 충돌체는 null 로 두고 건너뛴다. 인덱스는 colliderGroups 가 가리키므로 자리는 지킨다
            List(a?.length() ?: 0) {
                val c = a!!.getJSONObject(it)
                val shape = c.getJSONObject("shape")
                val sphere = shape.optJSONObject("sphere")
                val capsule = shape.optJSONObject("capsule")
                val s = sphere ?: capsule ?: return@List null
                SpringColliderInfo(
                    name(c.getInt("node")),
                    s.optJSONArray("offset").vec3(Vec3.ZERO),
                    s.optDouble("radius", 0.0).toFloat(),
                    capsule?.optJSONArray("tail").vec3(Vec3.ZERO).takeIf { capsule != null },
                )
            }
        }
    val groups =
        spring.optJSONArray("colliderGroups").let { a ->
            List(a?.length() ?: 0) {
                val ids = a!!.getJSONObject(it).getJSONArray("colliders")
                List(ids.length()) { k -> colliders[ids.getInt(k)] }.filterNotNull()
            }
        }
    val springs = spring.optJSONArray("springs") ?: return emptyList()
    return List(springs.length()) { i ->
        val s = springs.getJSONObject(i)
        val joints = s.getJSONArray("joints")
        Spring(
            List(joints.length()) {
                val j = joints.getJSONObject(it)
                SpringJointInfo(
                    name(j.getInt("node")),
                    j.optDouble("stiffness", 1.0).toFloat(),
                    j.optDouble("dragForce", 0.5).toFloat(),
                    j.optDouble("gravityPower", 0.0).toFloat(),
                    j.optJSONArray("gravityDir").vec3(Vec3(0f, -1f, 0f)),
                    j.optDouble("hitRadius", 0.0).toFloat(),
                )
            },
            s.optJSONArray("colliderGroups").let { g -> List(g?.length() ?: 0) { groups[g!!.getInt(it)] }.flatten() },
        )
    }
}
