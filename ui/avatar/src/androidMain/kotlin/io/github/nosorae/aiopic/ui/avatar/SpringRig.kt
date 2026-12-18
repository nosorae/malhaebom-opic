package io.github.nosorae.aiopic.ui.avatar

import android.opengl.Matrix
import com.google.android.filament.TransformManager
import kotlin.math.sqrt

/** VRM springBone 사슬을 Filament 뼈에 건다. 물리 계산은 공통 코드의 [SpringJoint] 가 한다. */
internal class SpringRig(
    springs: List<Spring>,
    entity: (String) -> Int,
    private val tm: TransformManager,
) {
    private class Link(
        val entity: Int,
        val bind: FloatArray,
        val joint: SpringJoint,
    )

    private class Collider(
        val entity: Int,
        val info: SpringColliderInfo,
    )

    private class Chain(
        val links: List<Link>,
        val colliders: List<Collider>,
    )

    private val chains: List<Chain>
    private val m = FloatArray(16)
    private val local = FloatArray(16)

    init {
        chains =
            springs.mapNotNull { s ->
                val entities = s.joints.map { entity(it.node) }
                if (entities.any { it == 0 }) return@mapNotNull null
                val links =
                    s.joints.zipWithNext().mapIndexed { i, (j, _) ->
                        val e = entities[i]
                        val child = entities[i + 1]
                        val bind = FloatArray(16).also { tm.getTransform(tm.getInstance(e), it) }
                        val childLocal = translation(FloatArray(16).also { tm.getTransform(tm.getInstance(child), it) })
                        val head = world(e)
                        val tail = world(child)
                        Link(
                            e,
                            bind,
                            SpringJoint(rotation(bind), childLocal.normalized(), (tail - head).length(), j.stiffness, j.drag, j.gravity, j.gravityDir, j.hitRadius)
                                .also { it.reset(tail) },
                        )
                    }
                Chain(links, s.colliders.mapNotNull { c -> entity(c.node).takeIf { it != 0 }?.let { Collider(it, c) } })
            }
    }

    /** 머리와 몸을 다 돌린 뒤 부른다. 부모 뼈가 움직인 만큼 머리카락이 뒤따른다. */
    fun update(dt: Float) {
        for (chain in chains) {
            val colliders =
                chain.colliders.map { c ->
                    tm.getWorldTransform(tm.getInstance(c.entity), m)
                    SpringCollider(point(m, c.info.offset), c.info.tail?.let { point(m, it) }, c.info.radius)
                }
            for (link in chain.links) {
                val i = tm.getInstance(link.entity)
                tm.getWorldTransform(tm.getParent(i).let(tm::getInstance), m)
                val head = world(link.entity)
                val q = link.joint.update(dt, rotation(m), head, colliders)
                setRotation(link.bind, q)
                tm.setTransform(i, local)
            }
        }
    }

    private fun world(e: Int) = translation(FloatArray(16).also { tm.getWorldTransform(tm.getInstance(e), it) })

    /** 처음 로컬 행렬의 이동과 크기는 두고 회전만 [q] 로 바꾼 행렬을 [local] 에 쓴다. */
    private fun setRotation(
        bind: FloatArray,
        q: Quat,
    ) {
        val (x, y, z, w) = q
        Matrix.setIdentityM(local, 0)
        local[0] = 1 - 2 * (y * y + z * z)
        local[1] = 2 * (x * y + z * w)
        local[2] = 2 * (x * z - y * w)
        local[4] = 2 * (x * y - z * w)
        local[5] = 1 - 2 * (x * x + z * z)
        local[6] = 2 * (y * z + x * w)
        local[8] = 2 * (x * z + y * w)
        local[9] = 2 * (y * z - x * w)
        local[10] = 1 - 2 * (x * x + y * y)
        for (c in 0..2) {
            val s = column(bind, c)
            for (k in 0..2) local[c * 4 + k] *= s
        }
        local[12] = bind[12]
        local[13] = bind[13]
        local[14] = bind[14]
    }

    private companion object {
        fun translation(m: FloatArray) = Vec3(m[12], m[13], m[14])

        fun point(
            m: FloatArray,
            p: Vec3,
        ) = Vec3(
            m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
            m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
            m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14],
        )

        fun column(
            m: FloatArray,
            c: Int,
        ) = sqrt(m[c * 4] * m[c * 4] + m[c * 4 + 1] * m[c * 4 + 1] + m[c * 4 + 2] * m[c * 4 + 2])

        /** 열 우선 4x4 행렬의 회전(크기를 뺀 것)을 쿼터니언으로. */
        fun rotation(m: FloatArray): Quat {
            val sx = column(m, 0)
            val sy = column(m, 1)
            val sz = column(m, 2)
            val r00 = m[0] / sx
            val r10 = m[1] / sx
            val r20 = m[2] / sx
            val r01 = m[4] / sy
            val r11 = m[5] / sy
            val r21 = m[6] / sy
            val r02 = m[8] / sz
            val r12 = m[9] / sz
            val r22 = m[10] / sz
            val trace = r00 + r11 + r22
            return when {
                trace > 0 -> {
                    val s = sqrt(trace + 1f) * 2
                    Quat((r21 - r12) / s, (r02 - r20) / s, (r10 - r01) / s, 0.25f * s)
                }

                r00 > r11 && r00 > r22 -> {
                    val s = sqrt(1f + r00 - r11 - r22) * 2
                    Quat(0.25f * s, (r01 + r10) / s, (r02 + r20) / s, (r21 - r12) / s)
                }

                r11 > r22 -> {
                    val s = sqrt(1f + r11 - r00 - r22) * 2
                    Quat((r01 + r10) / s, 0.25f * s, (r12 + r21) / s, (r02 - r20) / s)
                }

                else -> {
                    val s = sqrt(1f + r22 - r00 - r11) * 2
                    Quat((r02 + r20) / s, (r12 + r21) / s, 0.25f * s, (r10 - r01) / s)
                }
            }
        }
    }
}
