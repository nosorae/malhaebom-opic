package io.github.nosorae.aiopic.ui.avatar

import kotlin.math.sqrt

internal data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float,
) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)

    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)

    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)

    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

    fun length() = sqrt(dot(this))

    fun normalized() = length().let { if (it < 1e-8f) this else this * (1f / it) }

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
    }
}

internal data class Quat(
    val x: Float,
    val y: Float,
    val z: Float,
    val w: Float,
) {
    operator fun times(o: Quat) = Quat(
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    fun inverse() = Quat(-x, -y, -z, w)

    fun rotate(v: Vec3): Vec3 {
        val u = Vec3(x, y, z)
        val t = u.cross(v) * 2f
        return v + t * w + u.cross(t)
    }

    companion object {
        val IDENTITY = Quat(0f, 0f, 0f, 1f)

        /** 단위 벡터 [from] 을 [to] 로 돌리는 가장 짧은 회전. */
        fun between(
            from: Vec3,
            to: Vec3,
        ): Quat {
            val c = from.cross(to)
            val q = Quat(c.x, c.y, c.z, 1f + from.dot(to))
            val n = sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w)
            // ponytail: 정반대 방향(n=0)은 머리카락이 한 프레임에 180도 꺾일 때뿐이라 돌리지 않는다.
            return if (n < 1e-6f) IDENTITY else Quat(q.x / n, q.y / n, q.z / n, q.w / n)
        }
    }
}

/** 월드 좌표 충돌체. [b] 가 있으면 a 와 b 를 잇는 캡슐, 없으면 a 가 중심인 구다. */
internal class SpringCollider(
    val a: Vec3,
    val b: Vec3?,
    val radius: Float,
)

/**
 * VRM 1.0 springBone 의 마디 하나(VRMC_springBone 명세의 알고리즘). 마디 끝(자식 뼈 위치)을 점 하나로 보고 관성, 원래 방향으로
 * 돌아가는 힘, 중력을 더한 뒤 길이를 지키고 충돌체 밖으로 밀어낸다. 끝을 가리키도록 돌린 로컬 회전을 돌려준다.
 *
 * @param restRotation 처음 로컬 회전
 * @param axis 로컬 공간에서 자식 뼈로 가는 단위 방향
 * @param length 자식 뼈까지의 월드 길이
 */
internal class SpringJoint(
    private val restRotation: Quat,
    private val axis: Vec3,
    private val length: Float,
    private val stiffness: Float,
    private val drag: Float,
    private val gravity: Float,
    private val gravityDir: Vec3,
    private val hitRadius: Float,
) {
    /** 지금 마디 끝의 월드 위치. */
    var tail = Vec3.ZERO
        private set
    private var previous = Vec3.ZERO

    /** 처음 자세의 끝 위치로 되돌린다. 모델을 읽을 때와 오래 멈췄다 돌아올 때 부른다. */
    fun reset(at: Vec3) {
        tail = at
        previous = at
    }

    /**
     * @param parentRotation 부모 뼈의 지금 월드 회전
     * @param head 이 마디 뼈의 지금 월드 위치
     */
    fun update(
        dt: Float,
        parentRotation: Quat,
        head: Vec3,
        colliders: List<SpringCollider>,
    ): Quat {
        val rest = parentRotation * restRotation
        var next = tail + (tail - previous) * (1f - drag) + rest.rotate(axis) * (stiffness * dt) + gravityDir * (gravity * dt)
        next = head + (next - head).normalized() * length
        for (c in colliders) {
            val center = c.b?.let { closest(c.a, it, next) } ?: c.a
            val reach = c.radius + hitRadius
            val away = next - center
            if (away.length() < reach) next = head + (center + away.normalized() * reach - head).normalized() * length
        }
        previous = tail
        tail = next
        return restRotation * Quat.between(axis, rest.inverse().rotate(next - head).normalized())
    }

    private fun closest(
        a: Vec3,
        b: Vec3,
        p: Vec3,
    ): Vec3 {
        val ab = b - a
        val d = ab.dot(ab)
        if (d < 1e-12f) return a
        val t = ((p - a).dot(ab) / d).coerceIn(0f, 1f)
        return a + ab * t
    }
}
