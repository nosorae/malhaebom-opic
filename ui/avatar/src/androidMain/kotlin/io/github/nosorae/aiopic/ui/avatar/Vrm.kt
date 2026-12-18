package io.github.nosorae.aiopic.ui.avatar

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
    return VrmInfo(expressions, bones, lookAt?.optString("type") != "expression", scale, aims, upperFace)
}
