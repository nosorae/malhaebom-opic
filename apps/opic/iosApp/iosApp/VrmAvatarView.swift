import RealityKit
import Shared
import UIKit
import VRMRealityKit

/**
 * 대화 탭 원어민 캐릭터(#342). Kotlin 의 VrmAvatar 가 이 화면을 UIKitView 로 감싸고 프레임마다 AvatarDriver 값을 넘긴다.
 * VRMKit(MIT)이 VRM 1.0 을 읽고 RealityKit 으로 그린다. MToon 툰 재질, 머리카락 흔들림(springBone), 제약은 VRMKit 이 한다.
 * 앱에 하나만 만든다(VrmViews). 모델은 scripts/avatar/fetch_model.sh 가 앱 폴더에 둔다. 없으면 만들지 않아 빈 자리가 된다.
 */
final class VrmAvatarView: NSObject, VrmNativeView {
    static func make() -> VrmNativeView? {
        guard let url = Bundle.main.url(forResource: "avatar", withExtension: "vrm") else { return nil }
        return MainActor.assumeIsolated { VrmAvatarView(url: url) }
    }

    private let arView: ARView
    private let camera = PerspectiveCamera()
    private var model: VRMEntity?
    private var rest: [Int: simd_quatf] = [:]
    private var handles: [String: ExpressionHandle] = [:]
    private var weights: ExpressionWeights?
    private var head = (yaw: Float(0), pitch: Float(0), roll: Float(0), breath: Float(0))

    var view: UIView { arView }

    @MainActor
    private init(url: URL) {
        arView = ARView(frame: .zero, cameraMode: .nonAR, automaticallyConfigureSession: false)
        super.init()
        arView.renderOptions.insert(.disableMotionBlur)
        camera.camera.fieldOfViewInDegrees = Self.fov
        let anchor = AnchorEntity(world: .zero)
        anchor.addChild(camera)
        arView.scene.addAnchor(anchor)
        Task { @MainActor in
            do {
                let model = try await VRMEntityLoader(withURL: url, preparesFirstPerson: false).loadEntity()
                self.setUp(model, anchor: anchor)
            } catch {
                NSLog("VRM 을 읽지 못했다: \(error)")
            }
        }
    }

    @MainActor
    private func setUp(_ model: VRMEntity, anchor: AnchorEntity) {
        guard let instance = model.instance, let pose = model.pose else { return }
        anchor.addChild(model)
        self.model = model
        // VRM 은 T 자세로 온다. 팔을 70도 내려 서 있는 자세로 둔다(Android 와 같다). 소매 제약은 VRMKit 이 따라 푼다.
        for (bone, angle) in [(HumanoidBone.leftUpperArm, Float(-70)), (.rightUpperArm, 70)] {
            guard let node = instance.node(for: bone) else { continue }
            pose.setLocalRotation(pose.localTransform(ofNode: node).rotation * Self.rotation(0, 0, angle), ofNode: node)
        }
        for bone in [HumanoidBone.chest, .neck, .head] {
            if let node = instance.node(for: bone) { rest[node] = pose.localTransform(ofNode: node).rotation }
        }
        for info in instance.availableExpressions {
            if let handle = instance.expressionHandle(for: info.key) { handles[Self.name(of: info.key)] = handle }
        }
        weights = instance.makeExpressionWeights()
        // 머리 돌림은 neck 에 4할, head 에 6할 나눠 건다. 한 뼈에 몰면 목이 꺾여 보인다. 숨은 chest 를 살짝 젖힌다.
        model.setUpdateHandler({ [weak self] _ in self?.applyBones() }, at: .afterAnimation)
        model.setMToonLighting(direction: SIMD3<Float>(-0.3, -0.5, -1), color: SIMD3<Float>(1, 1, 1), ambient: SIMD3<Float>(0.35, 0.35, 0.35))
        // 상반신이 보이게 head 뼈 높이에 카메라를 맞춘다. VRM 1.0 은 +Z 를 바라본다.
        let headPosition = instance.node(for: .head).map { pose.worldPosition(ofNode: $0) } ?? SIMD3<Float>(0, 1.4, 0)
        let from = SIMD3<Float>(headPosition.x, headPosition.y + 0.03, Self.distance)
        camera.look(at: SIMD3<Float>(headPosition.x, headPosition.y - Self.drop, 0), from: from, relativeTo: nil)
    }

    @MainActor
    private func applyBones() {
        guard let model, let instance = model.instance, let pose = model.pose else { return }
        func turn(_ bone: HumanoidBone, _ yaw: Float, _ pitch: Float, _ roll: Float) {
            guard let node = instance.node(for: bone), let base = rest[node] else { return }
            pose.setLocalRotation(base * Self.rotation(yaw, pitch, roll), ofNode: node)
        }
        turn(.neck, -head.yaw * 0.4, head.pitch * 0.4, head.roll * 0.4)
        turn(.head, -head.yaw * 0.6, head.pitch * 0.6, head.roll * 0.6)
        turn(.chest, 0, -head.breath * 1.2, 0)
    }

    func pose(expressions: [String: KotlinFloat], headYaw: Float, headPitch: Float, headRoll: Float, lookX: Float, lookY: Float, breath: Float) {
        MainActor.assumeIsolated {
            guard let instance = model?.instance, var weights else { return }
            for (name, handle) in handles { weights[handle] = expressions[name]?.floatValue ?? 0 }
            instance.setExpressions(weights)
            self.weights = weights
            head = (headYaw, headPitch, headRoll, breath)
            // VRMKit 의 yaw 는 캐릭터 왼쪽이 양수다. lookX 는 캐릭터 오른쪽이 양수라 뒤집는다.
            instance.lookAtTarget = .angles(yaw: -lookX * Self.lookDegrees, pitch: lookY * Self.lookDegrees)
        }
    }

    func setBackground(red: Float, green: Float, blue: Float) {
        MainActor.assumeIsolated {
            arView.environment.background = .color(UIColor(red: CGFloat(red), green: CGFloat(green), blue: CGFloat(blue), alpha: 1))
        }
    }

    private static func name(of key: ExpressionKey) -> String {
        switch key {
        case .preset(let preset): preset.rawValue
        case .custom(let name): name
        }
    }

    /** 도 단위 Y(돌리기), X(숙이기), Z(갸웃) 회전. Android 의 Bone.rotate 와 같은 순서다. */
    private static func rotation(_ yaw: Float, _ pitch: Float, _ roll: Float) -> simd_quatf {
        let r = Float.pi / 180
        return simd_quatf(angle: yaw * r, axis: [0, 1, 0]) * simd_quatf(angle: pitch * r, axis: [1, 0, 0]) * simd_quatf(angle: roll * r, axis: [0, 0, 1])
    }

    private static let fov: Float = 24
    /** 카메라를 캐릭터 앞 몇 m 에 두나. 화면 전체 높이에 상반신이 차게 맞춘다. */
    private static let distance: Float = 2.4
    /** 카메라가 head 보다 몇 m 아래를 보나. 클수록 캐릭터가 화면 위로 올라간다. */
    private static let drop: Float = 0.22
    /** 시선 -1~1 을 눈 각도로 바꾼다. */
    private static let lookDegrees: Float = 10
}
