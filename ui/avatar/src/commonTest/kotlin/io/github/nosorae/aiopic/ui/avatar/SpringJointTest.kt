package io.github.nosorae.aiopic.ui.avatar

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** 머리(원점)에서 +X 로 0.1m 뻗은 머리카락 한 마디. */
class SpringJointTest {
    private fun joint(
        stiffness: Float = 1f,
        drag: Float = 0.4f,
        gravity: Float = 0f,
        hitRadius: Float = 0f,
    ) = SpringJoint(Quat.IDENTITY, Vec3(1f, 0f, 0f), 0.1f, stiffness, drag, gravity, Vec3(0f, -1f, 0f), hitRadius).also {
        it.reset(Vec3(0.1f, 0f, 0f))
    }

    private fun SpringJoint.run(
        frames: Int,
        head: Vec3 = Vec3.ZERO,
        colliders: List<SpringCollider> = emptyList(),
    ) = repeat(frames) { update(DT, Quat.IDENTITY, head, colliders) }

    @Test
    fun theTailLagsBehindWhenTheHeadMovesAndThenComesBack() {
        val j = joint()
        j.update(DT, Quat.IDENTITY, Vec3(0f, 0.05f, 0f), emptyList())

        assertTrue(j.tail.y < 0.05f, "머리가 위로 움직인 첫 프레임에는 끝이 덜 따라온다")
        j.run(240, head = Vec3(0f, 0.05f, 0f))
        assertTrue(abs(j.tail.y - 0.05f) < 0.005f && abs(j.tail.x - 0.1f) < 0.005f, "가만히 두면 처음 방향으로 돌아온다: ${j.tail}")
    }

    @Test
    fun gravityPullsASoftJointDown() {
        val j = joint(stiffness = 0.1f, gravity = 1f)
        j.run(120)

        assertTrue(j.tail.y < -0.03f, "중력이 끝을 아래로 당긴다: ${j.tail}")
    }

    @Test
    fun theLengthStaysTheSame() {
        val j = joint(stiffness = 0.1f, gravity = 1f)
        j.run(60, head = Vec3(0.02f, 0.03f, 0f))

        assertTrue(abs((j.tail - Vec3(0.02f, 0.03f, 0f)).length() - 0.1f) < 1e-4f)
    }

    @Test
    fun aColliderPushesTheTailOut() {
        val j = joint(stiffness = 0.1f, gravity = 1f, hitRadius = 0.01f)
        val sphere = SpringCollider(Vec3(0.1f, -0.06f, 0f), null, 0.04f)
        j.run(120, colliders = listOf(sphere))

        // 명세대로 밀어낸 뒤 길이를 다시 맞추므로 1mm 안쪽까지는 들어갈 수 있다.
        assertTrue((j.tail - sphere.a).length() >= 0.05f - 0.002f, "끝이 충돌체 안으로 들어가지 않는다: ${j.tail}")
    }

    @Test
    fun theRotationPointsTheBoneAtTheTail() {
        val j = joint(stiffness = 0.1f, gravity = 1f)
        j.run(120)
        val r = j.update(DT, Quat.IDENTITY, Vec3.ZERO, emptyList())

        val dir = r.rotate(Vec3(1f, 0f, 0f))
        assertTrue((dir - j.tail * 10f).length() < 1e-3f, "돌린 뼈 축이 끝을 가리킨다: $dir ${j.tail}")
    }

    private companion object {
        const val DT = 1f / 60
    }
}
