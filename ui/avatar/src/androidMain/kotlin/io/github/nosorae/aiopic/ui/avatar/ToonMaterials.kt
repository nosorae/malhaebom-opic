package io.github.nosorae.aiopic.ui.avatar

import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.VertexBuffer
import com.google.android.filament.gltfio.MaterialProvider
import java.nio.ByteBuffer

/**
 * glTF 재질을 모두 툰 재질(materials/toon.mat) 하나로 만든다. gltfio 가 기본색과 텍스처를 채우고 여기서 MToon 그늘 값을 채운다.
 * 재질 이름(label)으로 VRM 의 MToon 값을 찾는다. toon 은 glTF alphaMode 순서(OPAQUE, MASK, BLEND)의 세 벌이다.
 */
internal class ToonProvider(
    engine: Engine,
    toon: List<ByteBuffer>,
    private val values: Map<String, Toon>,
) : MaterialProvider {
    private val materials = toon.map { Material.Builder().payload(it, it.remaining()).build(engine) }

    override fun createMaterialInstance(
        config: MaterialProvider.MaterialKey,
        uvmap: IntArray,
        label: String?,
        extras: String?,
    ): MaterialInstance {
        // gltfio 가 어느 UV 세트를 쓸지 uvmap 에 적어 받는다. 툰 재질은 uv0 하나만 쓴다.
        config.constrainMaterial(uvmap)
        val t = label?.let(values::get)
        return materials[config.alphaMode].createInstance(label ?: "").apply {
            setParameter("shadeColor", t?.shade?.get(0) ?: 1f, t?.shade?.get(1) ?: 1f, t?.shade?.get(2) ?: 1f)
            setParameter("toony", t?.toony ?: 0.9f)
            setParameter("shift", t?.shift ?: 0f)
            setParameter("lightDirection", LIGHT[0], LIGHT[1], LIGHT[2])
        }
    }

    override fun getMaterial(
        config: MaterialProvider.MaterialKey,
        uvmap: IntArray,
        label: String?,
    ): Material = materials[config.alphaMode]

    override fun getMaterials(): Array<Material> = materials.toTypedArray()

    override fun needsDummyData(attrib: Int) = attrib == VertexBuffer.VertexAttribute.UV0.ordinal

    // 렌더러가 앱이 도는 동안 살아 있어서 지울 일이 없다.
    override fun destroyMaterials() = Unit

    override fun destroy() = Unit

    private companion object {
        /** 빛 쪽 방향(월드). 캐릭터 앞 위, 화면 오른쪽에서 비춘다. VRM 1.0 캐릭터는 +Z 를 본다. */
        val LIGHT = floatArrayOf(0.3f, 0.5f, 1f).let { v ->
            val n = kotlin.math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            floatArrayOf(v[0] / n, v[1] / n, v[2] / n)
        }
    }
}

/** MToon 외곽선 재질(materials/outline.mat). 재질 이름마다 인스턴스 하나. 외곽선이 없는 재질은 아무것도 쓰지 않는 인스턴스를 준다. */
internal class OutlineMaterials(
    engine: Engine,
    outline: ByteBuffer,
    private val values: Map<String, Toon>,
) {
    val material: Material = Material.Builder().payload(outline, outline.remaining()).build(engine)
    private val byName = mutableMapOf<String, MaterialInstance>()

    fun forMaterial(name: String): MaterialInstance = byName.getOrPut(name) {
        val t = values[name]
        material.createInstance(name).apply {
            setParameter("width", t?.outlineWidth ?: 0f)
            setParameter("color", t?.outlineColor?.get(0) ?: 0f, t?.outlineColor?.get(1) ?: 0f, t?.outlineColor?.get(2) ?: 0f)
            if ((t?.outlineWidth ?: 0f) <= 0f) {
                setColorWrite(false)
                setDepthWrite(false)
            }
        }
    }
}
