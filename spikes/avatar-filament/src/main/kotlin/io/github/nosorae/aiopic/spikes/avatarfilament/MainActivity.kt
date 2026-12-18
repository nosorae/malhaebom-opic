package io.github.nosorae.aiopic.spikes.avatarfilament

import android.app.Activity
import android.graphics.Color
import android.opengl.Matrix
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.Surface
import android.view.SurfaceView
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Material
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarDirector
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarPose
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarState
import io.github.nosorae.aiopic.libs.lipsync.api.Mouth
import org.json.JSONObject
import java.nio.ByteBuffer
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.nanoseconds

/**
 * VRM 을 Filament 로 그리고, 원어민 말소리에 맞춰 입, 표정, 머리, 눈을 움직인다.
 * 재질은 gltfio 기본(KHR_materials_unlit 폴백)이다. MToon 외곽선과 툰 셰이딩은 다음 노드가 한다.
 */
class MainActivity :
    Activity(),
    Choreographer.FrameCallback {
    private lateinit var engine: Engine
    private lateinit var renderer: Renderer
    private lateinit var view: View
    private lateinit var camera: Camera
    private lateinit var asset: FilamentAsset
    private lateinit var animator: Animator
    private lateinit var loader: AssetLoader
    private lateinit var materials: UbershaderProvider
    private lateinit var resources: ResourceLoader
    private lateinit var vrm: VrmInfo
    private lateinit var performance: Performance
    private lateinit var caption: TextView
    private val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var swapChain: SwapChain? = null

    private val director = AvatarDirector()
    private var state = AvatarState.Idle
    private var stateSince = 0L

    /** 표정 이름 -> (렌더러블 인스턴스, 모프 번호, 무게) */
    private val morphs = mutableMapOf<String, List<Triple<Int, Int, Float>>>()
    private val upperMorphs = mutableMapOf<String, List<Triple<Int, Int, Float>>>()
    private val morphWeights = mutableMapOf<Int, FloatArray>()
    private val rig = mutableMapOf<String, Bone>()

    private var compiling = -1
    private var compiled = 0
    private var lastFrame = 0L
    private val intervals = ArrayList<Float>()
    private val work = ArrayList<Float>()
    private var skipped = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Utils.init()
        // TextureView 는 에뮬레이터 녹화에서 듣는 동안 화면이 멈춰 찍혔다. SurfaceView 를 화면 위에 투명하게 얹는다.
        val texture = SurfaceView(this).apply { setZOrderOnTop(true) }
        caption =
            TextView(this).apply {
                setTextColor(Color.rgb(40, 36, 60))
                textSize = 18f
                setPadding(48, 0, 48, 120)
                gravity = Gravity.CENTER
            }
        setContentView(
            FrameLayout(this).apply {
                // 배경이 투명하게 그려지는지 보이려고 뒤에 색을 둔다. 실제 앱에서는 Compose 화면이 이 자리에 온다.
                setBackgroundColor(Color.rgb(226, 222, 240))
                // 실제 화면처럼 위 6할에 캐릭터, 아래에 자막을 둔다.
                addView(texture, FrameLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.62).toInt()))
                addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            },
        )

        engine = Engine.create()
        renderer = engine.createRenderer()
        renderer.clearOptions = renderer.clearOptions.apply {
            clear = true
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        }
        view = engine.createView()
        view.blendMode = View.BlendMode.TRANSLUCENT
        view.scene = engine.createScene()
        camera = engine.createCamera(EntityManager.get().create())
        view.camera = camera

        ui.isOpaque = false
        ui.renderCallback =
            object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swapChain?.let { engine.destroySwapChain(it) }
                    swapChain = engine.createSwapChain(surface, ui.swapChainFlags)
                }

                override fun onDetachedFromSurface() {
                    swapChain?.let {
                        engine.destroySwapChain(it)
                        engine.flushAndWait()
                    }
                    swapChain = null
                }

                override fun onResized(
                    width: Int,
                    height: Int,
                ) {
                    view.viewport = Viewport(0, 0, width, height)
                    camera.setProjection(24.0, width.toDouble() / height, 0.05, 20.0, Camera.Fov.VERTICAL)
                }
            }
        ui.attachTo(texture)

        loadAvatar()
        performance = Performance(assets)
    }

    private fun loadAvatar() {
        val bytes = assets.open("avatar.vrm").use { it.readBytes() }
        val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip() as ByteBuffer
        vrm = readVrm(buffer)
        materials = UbershaderProvider(engine)
        loader = AssetLoader(engine, materials, EntityManager.get())
        resources = ResourceLoader(engine)
        asset = loader.createAsset(buffer) ?: error("VRM 을 읽지 못했다")
        resources.loadResources(asset)
        asset.releaseSourceData()
        view.scene!!.addEntities(asset.entities)
        animator = asset.instance.animator
        // gltfio 재질은 처음 그릴 때 셰이더를 만든다. 에뮬레이터에서 첫 몇 초 안에 1.7초 멈췄다.
        // 모든 변형을 미리 만들고, 다 되면 말을 시작한다.
        val used = asset.instance.materialInstances.map { it.material }.distinct()
        compiling = used.size
        val main = android.os.Handler(mainLooper)
        for (m in used) m.compile(Material.CompilerPriorityQueue.HIGH, Material.UserVariantFilterBit.ALL, main) { compiled++ }

        val rm = engine.renderableManager
        fun resolve(binds: List<MorphBind>) = binds.mapNotNull { b ->
            val e = asset.getFirstEntityByName(b.node)
            if (e == 0 || !rm.hasComponent(e)) return@mapNotNull null
            val inst = rm.getInstance(e)
            morphWeights.getOrPut(inst) { FloatArray(rm.getMorphTargetCount(inst)) }
            Triple(inst, b.index, b.weight)
        }
        for ((name, binds) in vrm.expressions) morphs[name] = resolve(binds)
        for ((name, binds) in vrm.upperFace) if (binds.isNotEmpty()) upperMorphs[name] = resolve(binds)
        val tm = engine.transformManager
        for (bone in listOf("chest", "neck", "head", "leftEye", "rightEye")) {
            val name = vrm.bones[bone] ?: continue
            val e = asset.getFirstEntityByName(name)
            if (e != 0) rig[bone] = Bone(e, tm)
        }
        // VRM 은 T 자세로 온다. 팔을 70도 내려 서 있는 자세로 둔다.
        // 아래팔을 바라보는 aim 제약 노드(소매)도 같은 회전을 줘서 제약을 푼 것과 같게 맞춘다. 제약 전체 구현은 다음 노드다.
        for ((side, angle) in listOf("left" to -70f, "right" to 70f)) {
            val arm = vrm.bones["${side}UpperArm"] ?: continue
            val lower = vrm.bones["${side}LowerArm"]
            for (name in listOf(arm) + vrm.aims[lower].orEmpty()) {
                val e = asset.getFirstEntityByName(name)
                if (e != 0) Bone(e, tm).rotate(0f, 0f, angle)
            }
        }
        Log.i(TAG, "표정 ${morphs.count { it.value.isNotEmpty() }}개, 뼈 ${rig.keys}, 시선 ${if (vrm.lookAtBone) "뼈" else "표정"}")

        // 상반신이 보이게 head 뼈 높이에 카메라를 맞춘다. VRM 1.0 은 +Z 를 바라본다.
        val head = FloatArray(16).also { tm.getWorldTransform(tm.getInstance(rig.getValue("head").entity), it) }
        val y = head[13].toDouble()
        camera.lookAt(head[12].toDouble(), y + 0.03, 1.5, head[12].toDouble(), y - 0.07, 0.0, 0.0, 1.0, 0.0)
    }

    override fun onResume() {
        super.onResume()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onPause() {
        super.onPause()
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        performance.close()
        ui.detach()
        loader.destroyAsset(asset)
        materials.destroyMaterials()
        materials.destroy()
        resources.destroy()
        loader.destroy()
        engine.destroy()
    }

    override fun doFrame(frameTimeNanos: Long) {
        Choreographer.getInstance().postFrameCallback(this)
        val begin = System.nanoTime()
        val dt = if (lastFrame == 0L) 16_666_667L else frameTimeNanos - lastFrame
        lastFrame = frameTimeNanos

        if (compiled == compiling && !performance.isAlive) performance.start()
        while (true) {
            val event = performance.events.poll() ?: break
            event { next, text ->
                state = next
                stateSince = frameTimeNanos
                director.setState(next)
                if (text != null) director.onSpokenText(text)
                caption.text = text ?: if (next == AvatarState.Thinking) "…" else ""
            }
        }
        // 들을 때는 사용자가 1초 말하고 0.7초 쉬는 것처럼 흉내 낸다. 쉬는 틈에 원어민이 맞장구로 끄덕인다.
        if (state == AvatarState.Listening) {
            val t = (frameTimeNanos - stateSince) / 1e9 % 1.7
            director.onUserLevel(if (t < 1.0) 0.6f else 0f)
        }

        val clip = performance.clip
        val mouth =
            if (clip == null) {
                Mouth.Closed
            } else {
                val played = performance.track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                // 사람은 입이 소리보다 30ms 먼저 움직일 때 덜 어색하게 느낀다.
                clip.lipSync.mouthAt(played - clip.start + 720)
            }
        apply(director.update(dt.nanoseconds, mouth))

        val chain = swapChain
        if (chain != null && renderer.beginFrame(chain, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        } else if (performance.isAlive) {
            skipped++
        }
        record(dt, System.nanoTime() - begin)
    }

    private fun apply(pose: AvatarPose) {
        for (w in morphWeights.values) w.fill(0f)
        // 입이 열려 있는 만큼 감정 표정을 눈과 눈썹 모프로 옮긴다. 입은 립싱크가 맡는다.
        val open = MOUTH.sumOf { pose.expressions[it]?.toDouble() ?: 0.0 }.toFloat()
        val talk = (open * 5f).coerceIn(0f, 1f)
        for ((name, value) in pose.expressions) {
            val upper = upperMorphs[name]
            val parts =
                if (upper == null || talk == 0f) {
                    listOf(morphs[name].orEmpty() to value)
                } else {
                    listOf(morphs[name].orEmpty() to value * (1 - talk), upper to value * talk)
                }
            for ((binds, v) in parts) {
                for ((inst, index, weight) in binds) {
                    val w = morphWeights.getValue(inst)
                    if (index < w.size) w[index] = (w[index] + v * weight).coerceIn(0f, 1f)
                }
            }
        }
        val rm = engine.renderableManager
        for ((inst, w) in morphWeights) rm.setMorphWeights(inst, w, 0)

        // 머리 돌림은 neck 에 4할, head 에 6할 나눠 건다. 한 뼈에 몰면 목이 꺾여 보인다.
        // 오른쪽(캐릭터 기준)으로 돌리기는 Y 축 음수, 숙이기는 X 축 양수다.
        rig["neck"]?.rotate(-pose.headYaw * 0.4f, pose.headPitch * 0.4f, pose.headRoll * 0.4f)
        rig["head"]?.rotate(-pose.headYaw * 0.6f, pose.headPitch * 0.6f, pose.headRoll * 0.6f)
        rig["chest"]?.rotate(0f, -pose.breath * 1.2f, 0f)
        if (vrm.lookAtBone) {
            val yaw = -pose.lookX * vrm.lookDegrees
            val pitch = -pose.lookY * vrm.lookDegrees
            rig["leftEye"]?.rotate(yaw, pitch, 0f)
            rig["rightEye"]?.rotate(yaw, pitch, 0f)
        } else {
            setLookExpressions(pose)
        }
        animator.updateBoneMatrices()
    }

    /** lookAt 이 expression 인 모델은 lookUp 같은 표정으로 시선을 건다. */
    private fun setLookExpressions(pose: AvatarPose) {
        val rm = engine.renderableManager
        val look =
            mapOf(
                "lookRight" to pose.lookX.coerceAtLeast(0f),
                "lookLeft" to (-pose.lookX).coerceAtLeast(0f),
                "lookUp" to pose.lookY.coerceAtLeast(0f),
                "lookDown" to (-pose.lookY).coerceAtLeast(0f),
            )
        for ((name, value) in look) {
            for ((inst, index, weight) in morphs[name].orEmpty()) {
                val w = morphWeights.getValue(inst)
                w[index] = (w[index] + value * weight).coerceIn(0f, 1f)
                rm.setMorphWeights(inst, w, 0)
            }
        }
    }

    /** 말을 시작한 뒤 1200 프레임(약 20초)마다 프레임 간격과 한 프레임 일의 평균, 95퍼센타일을 로그에 남긴다. */
    private fun record(
        dt: Long,
        spent: Long,
    ) {
        if (!performance.isAlive) return // 셰이더 준비가 끝나 말을 시작한 뒤부터 잰다.
        intervals += dt / 1e6f
        work += spent / 1e6f
        if (intervals.size < 1200) return
        fun stats(x: List<Float>) = x.sorted().let {
            JSONObject()
                .put("avg", it.average())
                .put("p95", it[(it.size * 0.95).toInt()])
                .put("p99", it[(it.size * 0.99).toInt()])
                .put("max", it.last())
        }
        val json = JSONObject().put("frames", intervals.size).put("skipped", skipped).put("intervalMs", stats(intervals)).put("workMs", stats(work))
        Log.i(TAG, "AVATAR_STATS $json")
        intervals.clear()
        work.clear()
        skipped = 0
    }

    private companion object {
        const val TAG = "AvatarFilament"
        val MOUTH = listOf("aa", "ih", "ou", "ee", "oh")
    }
}

/**
 * 뼈 하나. 처음 자세(bind pose)를 기억해 두고 그 위에 회전을 곱한다.
 * VRM 1.0 뼈는 축이 정규화돼 있지 않아서, 회전을 부모의 처음 월드 회전 기준으로 바꿔 건다.
 * TransformManager 인스턴스 번호는 Filament 가 컴포넌트를 재배치하면 바뀐다.
 * 처음 받은 번호를 들고 있으면 다른 노드를 돌리게 되어 끄덕임이 화면에 안 나왔다. 엔티티를 들고 매번 번호를 묻는다.
 */
private class Bone(
    val entity: Int,
    private val tm: com.google.android.filament.TransformManager,
) {
    private val bind = FloatArray(16).also { tm.getTransform(tm.getInstance(entity), it) }
    private val parent = FloatArray(16)
    private val parentT = FloatArray(16)
    private val r = FloatArray(16)
    private val tmp = FloatArray(16)
    private val out = FloatArray(16)

    init {
        val p = tm.getParent(tm.getInstance(entity))
        if (p != 0) tm.getWorldTransform(tm.getInstance(p), parent) else Matrix.setIdentityM(parent, 0)
        // 크기를 빼고 회전만 남긴다.
        for (c in 0..2) {
            val n = sqrt(parent[c * 4] * parent[c * 4] + parent[c * 4 + 1] * parent[c * 4 + 1] + parent[c * 4 + 2] * parent[c * 4 + 2])
            for (k in 0..2) parent[c * 4 + k] /= n
        }
        parent[12] = 0f
        parent[13] = 0f
        parent[14] = 0f
        Matrix.transposeM(parentT, 0, parent, 0)
    }

    /** 월드 축 기준 도 단위 회전. Y, X, Z 순서로 곱한다. */
    fun rotate(
        yaw: Float,
        pitch: Float,
        roll: Float,
    ) {
        Matrix.setRotateM(r, 0, yaw, 0f, 1f, 0f)
        Matrix.rotateM(r, 0, pitch, 1f, 0f, 0f)
        Matrix.rotateM(r, 0, roll, 0f, 0f, 1f)
        // 부모 공간의 회전 = P^T R P
        Matrix.multiplyMM(tmp, 0, r, 0, parent, 0)
        Matrix.multiplyMM(r, 0, parentT, 0, tmp, 0)
        Matrix.multiplyMM(out, 0, r, 0, bind, 0)
        out[12] = bind[12]
        out[13] = bind[13]
        out[14] = bind[14]
        tm.setTransform(tm.getInstance(entity), out)
    }
}
