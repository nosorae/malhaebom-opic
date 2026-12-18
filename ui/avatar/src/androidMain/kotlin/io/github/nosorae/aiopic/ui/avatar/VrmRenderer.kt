package io.github.nosorae.aiopic.ui.avatar

import android.graphics.Color
import android.opengl.Matrix
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Material
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.TransformManager
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarPose
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * VRM 하나를 Filament 로 그린다. 모든 호출은 메인 스레드에서 한다.
 * 재질은 gltfio 기본(KHR_materials_unlit 폴백)이다. MToon 외곽선과 툰 셰이딩, 머리카락 흔들림은 다음 노드가 한다.
 * 엔진을 새로 만들면 셰이더를 다시 만드느라 몇 초 동안 그리지 못한다. 그래서 앱이 도는 동안 하나만 두고 화면만 붙였다 뗀다.
 */
internal class VrmRenderer(model: ByteArray) {
    init {
        // 클래스를 읽기만 해도 네이티브를 올리면 Filament 가 없는 호스트 테스트가 죽는다. 만들 때 올린다.
        Gltfio.init()
    }

    private val engine = Engine.create()
    private val renderer = engine.createRenderer()
    private val view = engine.createView()
    private val camera = engine.createCamera(EntityManager.get().create())
    private var ui: UiHelper? = null
    private var attached: TextureView? = null
    private var swapChain: SwapChain? = null
    private val materials = UbershaderProvider(engine)
    private val loader = AssetLoader(engine, materials, EntityManager.get())
    private val resources = ResourceLoader(engine)
    private val asset: FilamentAsset
    private val vrm: VrmInfo

    /** 표정 이름 -> (렌더러블 인스턴스, 모프 번호, 무게) */
    private val morphs = mutableMapOf<String, List<Triple<Int, Int, Float>>>()
    private val upperMorphs = mutableMapOf<String, List<Triple<Int, Int, Float>>>()
    private val morphWeights = mutableMapOf<Int, FloatArray>()
    private val rig = mutableMapOf<String, Bone>()

    init {
        view.scene = engine.createScene()
        // 기본 톤 매핑(ACES)은 흰 배경과 피부를 누렇게 누른다. 툰 재질은 텍스처 색 그대로가 맞아서 선형으로 둔다.
        view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(engine)
        view.camera = camera

        val buffer = ByteBuffer.allocateDirect(model.size).put(model).flip() as ByteBuffer
        vrm = readVrm(buffer)
        asset = loader.createAsset(buffer) ?: run {
            engine.destroy()
            error("VRM 을 읽지 못했다")
        }
        resources.loadResources(asset)
        asset.releaseSourceData()
        view.scene!!.addEntities(asset.entities)
        // gltfio 재질은 처음 그릴 때 셰이더를 만들어 첫 몇 초에 멈춘다. 모든 변형을 미리 만들어 둔다.
        for (m in asset.instance.materialInstances.map { it.material }.distinct()) {
            m.compile(Material.CompilerPriorityQueue.HIGH, Material.UserVariantFilterBit.ALL, null, null)
        }
        bindExpressions()
        val tm = engine.transformManager
        for (bone in listOf("chest", "neck", "head", "leftEye", "rightEye")) {
            val e = vrm.bones[bone]?.let(asset::getFirstEntityByName) ?: continue
            if (e != 0) rig[bone] = Bone(e, tm)
        }
        lowerArms(tm)
        // 상반신이 보이게 head 뼈 높이에 카메라를 맞춘다. VRM 1.0 은 +Z 를 바라본다.
        val head = FloatArray(16).also { tm.getWorldTransform(tm.getInstance(rig.getValue("head").entity), it) }
        val x = head[12].toDouble()
        val y = head[13].toDouble()
        camera.lookAt(x, y + 0.03, DISTANCE, x, y - DROP, 0.0, 0.0, 1.0, 0.0)
    }

    private fun bindExpressions() {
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
    }

    /**
     * VRM 은 T 자세로 온다. 팔을 70도 내려 서 있는 자세로 둔다.
     * 아래팔을 바라보는 aim 제약 노드(소매)도 같은 회전을 줘서 제약을 푼 것과 같게 맞춘다. 제약 전체 구현은 다음 노드다.
     */
    private fun lowerArms(tm: TransformManager) {
        for ((side, angle) in listOf("left" to -70f, "right" to 70f)) {
            val arm = vrm.bones["${side}UpperArm"] ?: continue
            for (name in listOf(arm) + vrm.aims[vrm.bones["${side}LowerArm"]].orEmpty()) {
                val e = asset.getFirstEntityByName(name)
                if (e != 0) Bone(e, tm).rotate(0f, 0f, angle)
            }
        }
    }

    /** [background] 는 Compose 배경(sRGB)이다. 다크 모드가 바뀌면 다시 부른다. */
    fun setBackground(background: Int) {
        renderer.clearOptions = renderer.clearOptions.apply {
            clear = true
            // Filament 는 선형 색으로 칠한다. Compose 배경과 같아 보이게 바꿔 넣는다.
            clearColor = doubleArrayOf(linear(Color.red(background)), linear(Color.green(background)), linear(Color.blue(background)), 1.0)
        }
    }

    /** [surface] 에 그린다. 탭에 돌아올 때마다 새 화면이 붙는다. */
    fun attach(surface: TextureView) {
        // 옛 화면이 아직 붙어 있으면 먼저 뗀다. 그대로 두면 옛 화면이 사라질 때 새 swap chain 을 지운다.
        ui?.detach()
        val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        helper.renderCallback =
            object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swapChain?.let { engine.destroySwapChain(it) }
                    swapChain = engine.createSwapChain(surface, helper.swapChainFlags)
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
                    camera.setProjection(FOV, width.toDouble() / height, 0.05, 20.0, Camera.Fov.VERTICAL)
                }
            }
        helper.attachTo(surface)
        ui = helper
        attached = surface
    }

    /** 탭 전환 애니메이션 동안에는 새 화면이 먼저 붙고 옛 화면이 나중에 떨어진다. 지금 붙은 화면일 때만 뗀다. */
    fun detach(surface: TextureView) {
        if (surface !== attached) return
        ui?.detach()
        ui = null
        attached = null
    }

    /** [surface] 가 지금 붙은 화면일 때만 그린다. 탭 전환 동안 옛 화면의 프레임 고리가 자세를 덮어쓰지 않게 한다. */
    fun render(
        surface: TextureView?,
        frameTimeNanos: Long,
        pose: AvatarPose,
    ) {
        if (surface == null || surface !== attached) return
        apply(pose)
        val chain = swapChain ?: return
        if (renderer.beginFrame(chain, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    private fun apply(pose: AvatarPose) {
        for (w in morphWeights.values) w.fill(0f)
        // VRoid 계열 감정 표정은 입까지 바꾼다. 입이 열려 있는 만큼 감정을 눈과 눈썹 모프로 옮기고 입은 립싱크가 맡는다.
        val open = MOUTH.sumOf { pose.expressions[it]?.toDouble() ?: 0.0 }.toFloat()
        val talk = (open * 5f).coerceIn(0f, 1f)
        for ((name, value) in pose.expressions) {
            val upper = upperMorphs[name]
            if (upper == null || talk == 0f) {
                add(morphs[name].orEmpty(), value)
            } else {
                add(morphs[name].orEmpty(), value * (1 - talk))
                add(upper, value * talk)
            }
        }
        if (!vrm.lookAtBone) {
            add(morphs["lookRight"].orEmpty(), pose.lookX.coerceAtLeast(0f))
            add(morphs["lookLeft"].orEmpty(), (-pose.lookX).coerceAtLeast(0f))
            add(morphs["lookUp"].orEmpty(), pose.lookY.coerceAtLeast(0f))
            add(morphs["lookDown"].orEmpty(), (-pose.lookY).coerceAtLeast(0f))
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
        }
        asset.instance.animator.updateBoneMatrices()
    }

    private fun add(
        binds: List<Triple<Int, Int, Float>>,
        value: Float,
    ) {
        for ((inst, index, weight) in binds) {
            val w = morphWeights.getValue(inst)
            if (index < w.size) w[index] = (w[index] + value * weight).coerceIn(0f, 1f)
        }
    }

    private companion object {
        val MOUTH = listOf("aa", "ih", "ou", "ee", "oh")
        const val FOV = 24.0

        /** 카메라를 캐릭터 앞 몇 m 에 두나. 화면 전체 높이에 상반신이 차게 맞춘다. */
        const val DISTANCE = 2.4

        /** 카메라가 head 보다 몇 m 아래를 보나. 클수록 캐릭터가 화면 위로 올라간다. */
        const val DROP = 0.22

        fun linear(c: Int) = (c / 255.0).pow(2.2)
    }
}

/**
 * 뼈 하나. 처음 자세(bind pose)를 기억해 두고 그 위에 회전을 곱한다.
 * VRM 1.0 뼈는 축이 정규화돼 있지 않아서, 회전을 부모의 처음 월드 회전 기준으로 바꿔 건다.
 * TransformManager 인스턴스 번호는 Filament 가 컴포넌트를 재배치하면 바뀐다. 엔티티를 들고 쓸 때마다 번호를 묻는다.
 */
private class Bone(
    val entity: Int,
    private val tm: TransformManager,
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
