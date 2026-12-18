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
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarPose
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * VRM 하나를 Filament 로 그린다. 모든 호출은 메인 스레드에서 한다.
 * 재질은 MToon 그늘만 옮긴 툰 재질이다(materials/toon.mat). 외곽선은 같은 에셋의 두 번째 인스턴스를 부풀려 뒷면만 그린다(inverted hull).
 * 두 번째 인스턴스는 메시를 첫 인스턴스와 나눠 쓰고 뼈와 모프만 매 프레임 따라 맞춘다. 머리카락은 springBone 이 움직인다.
 * 엔진을 새로 만들면 셰이더를 다시 만드느라 몇 초 동안 그리지 못한다. 그래서 앱이 도는 동안 하나만 두고 화면만 붙였다 뗀다.
 */
internal class VrmRenderer(
    model: ByteArray,
    toon: List<ByteArray>,
    outline: ByteArray,
) {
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
    private val resources = ResourceLoader(engine)
    private val vrm: VrmInfo
    private val asset: FilamentAsset
    private val main: FilamentInstance
    private val hull: FilamentInstance

    /** 첫 인스턴스의 노드 이름 -> 엔티티. 인스턴스가 둘이라 asset.getFirstEntityByName 은 어느 쪽인지 알 수 없다. */
    private val byName = mutableMapOf<String, Int>()

    /** 렌더러블 인스턴스 -> 같은 노드의 외곽선 인스턴스 쪽 렌더러블 인스턴스. 모프를 같이 건다. */
    private val mirror = mutableMapOf<Int, Int>()

    // 첫 인스턴스와 외곽선 인스턴스의 노드를 같은 순서로 짝지어 둔다. 매 프레임 entities 를 다시 받으면 JNI 배열이 새로 생긴다
    private val pairs by lazy { main.entities.zip(hull.entities) }
    private val springs: SpringRig
    private var lastFrame = 0L
    private val transform = FloatArray(16)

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
        val provider = ToonProvider(engine, toon.map(::direct), vrm.toon)
        val outlines = OutlineMaterials(engine, direct(outline), vrm.toon)
        val instances = arrayOfNulls<FilamentInstance>(2)
        asset = AssetLoader(engine, provider, EntityManager.get()).createInstancedAsset(buffer, instances) ?: run {
            engine.destroy()
            error("VRM 을 읽지 못했다")
        }
        main = instances[0]!!
        hull = instances[1]!!
        resources.loadResources(asset)
        asset.releaseSourceData()
        view.scene!!.addEntities(asset.entities)
        for (e in main.entities) asset.getName(e)?.let { byName.putIfAbsent(it, e) }
        useOutlines(outlines)
        // 재질은 처음 그릴 때 셰이더를 만들어 첫 몇 초에 멈춘다. 모든 변형을 미리 만들어 둔다.
        for (m in provider.materials + outlines.material) {
            m.compile(Material.CompilerPriorityQueue.HIGH, Material.UserVariantFilterBit.ALL, null, null)
        }
        bindExpressions()
        val tm = engine.transformManager
        for (bone in listOf("chest", "neck", "head", "leftEye", "rightEye")) {
            val e = vrm.bones[bone]?.let(::entity) ?: continue
            if (e != 0) rig[bone] = Bone(e, tm)
        }
        lowerArms(tm)
        springs = SpringRig(vrm.springs, ::entity, tm)
        // 상반신이 보이게 head 뼈 높이에 카메라를 맞춘다. VRM 1.0 은 +Z 를 바라본다.
        val head = FloatArray(16).also { tm.getWorldTransform(tm.getInstance(rig.getValue("head").entity), it) }
        val x = head[12].toDouble()
        val y = head[13].toDouble()
        camera.lookAt(x, y + 0.03, DISTANCE, x, y - DROP, 0.0, 0.0, 1.0, 0.0)
    }

    private fun entity(name: String) = byName[name] ?: 0

    /** 외곽선 인스턴스의 프리미티브마다 같은 자리 툰 재질 이름에 맞는 외곽선 재질을 건다. */
    private fun useOutlines(outlines: OutlineMaterials) {
        val rm = engine.renderableManager
        for ((m, h) in pairs) {
            if (!rm.hasComponent(m)) continue
            val mi = rm.getInstance(m)
            val hi = rm.getInstance(h)
            mirror[mi] = hi
            for (p in 0 until rm.getPrimitiveCount(mi)) {
                rm.setMaterialInstanceAt(hi, p, outlines.forMaterial(rm.getMaterialInstanceAt(mi, p).name))
            }
        }
    }

    private fun bindExpressions() {
        val rm = engine.renderableManager

        fun resolve(binds: List<MorphBind>) = binds.mapNotNull { b ->
            val e = entity(b.node)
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
                val e = entity(name)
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
        // 탭에 오래 없다 돌아오면 간격이 몇 분이다. 머리카락이 한 번에 튀지 않게 자른다.
        val dt = if (lastFrame == 0L) 1f / 60 else ((frameTimeNanos - lastFrame) / 1e9f).coerceIn(0f, 1f / 20)
        lastFrame = frameTimeNanos
        springs.update(dt)
        follow()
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
        for ((inst, w) in morphWeights) {
            rm.setMorphWeights(inst, w, 0)
            mirror[inst]?.let { rm.setMorphWeights(it, w, 0) }
        }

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
    }

    /** 외곽선 인스턴스의 노드를 첫 인스턴스와 같은 자세로 맞추고 두 인스턴스의 스키닝 행렬을 새로 만든다. */
    private fun follow() {
        val tm = engine.transformManager
        for ((m, h) in pairs) {
            if (!tm.hasComponent(m)) continue
            tm.getTransform(tm.getInstance(m), transform)
            tm.setTransform(tm.getInstance(h), transform)
        }
        main.animator.updateBoneMatrices()
        hull.animator.updateBoneMatrices()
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

        fun direct(bytes: ByteArray) = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip() as ByteBuffer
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
