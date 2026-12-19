import XCTest

/**
 * 앱이 읽는 실행 인자. reset 은 Kotlin 의 `UiTestLaunch` 와 같다. 나머지는 디버깅 스위치(`DebugSwitches`)를 켠다.
 * 스위치는 NSUserDefaults 의 `debug_tools.<key>` 라서 `-key YES` 실행 인자로 켜진다. 테스트는 Debug 구성이라 실제 디버깅 모듈이 읽는다.
 */
enum UITestLaunch {
    /** 저장된 키, 설정, DB 를 지우고 첫 실행처럼 시작한다. */
    static let reset = ["ui-test-reset"]
    /** Gemini 대신 늘 "OK" 를 돌려주는 가짜를 쓴다. 가짜 키가 키 확인을 넘는다. */
    static let fakeGemini = ["-debug_tools.fake_gemini", "YES"]
    /** Gemini 요청을 3초 늦게 보낸다. 처리 중 표시를 볼 때 쓴다. */
    static let slowGemini = ["-debug_tools.slow_response", "YES"]
}

extension XCUIApplication {
    /** Compose testTag 는 iOS 접근성 식별자로 나온다. */
    func tag(_ id: String) -> XCUIElement {
        descendants(matching: .any).matching(identifier: id).firstMatch
    }

    /** 화면 밖이면 위로 밀어 올린다. 스크롤이 멈춰 위치가 두 번 연달아 같을 때 누른다. 움직이는 중에 누르면 스크롤만 멈추고 눌리지 않는다. */
    /** 보이는 글의 앞부분으로 찾는다. Compose 의 제목(heading)은 staticText 가 아니라 다른 종류로 잡혀 종류를 가리지 않는다. */
    func text(_ label: String) -> XCUIElement {
        descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
    }

    func tapTag(_ id: String, timeout: TimeInterval = 20) {
        let element = tag(id)
        let deadline = Date().addingTimeInterval(timeout)
        var last = CGRect.null
        while Date() < deadline {
            if element.exists, element.isHittable, element.isEnabled {
                if element.frame == last {
                    element.tap()
                    return
                }
                last = element.frame
            } else if element.exists, !element.isHittable {
                swipeUp(velocity: .slow)
            }
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTFail("\(id) 를 \(Int(timeout))초 안에 누를 수 없다")
    }

    /** 첫 실행이면 가짜 키를 넣고 음성 전송에 동의한다. 탭 바가 보이면 그대로 둔다. */
    func passFirstLaunch() {
        let field = tag("key-field")
        let talkTab = tabBars.buttons["대화"]
        XCTAssertTrue(waitUntil(30) { field.exists || talkTab.exists }, "키 입력과 대화 탭 둘 다 보이지 않는다")
        guard field.exists else { return }
        tapTag("key-provider-gemini")
        field.tap()
        typeText("test-key")
        tapTag("key-submit")
        tapTag("consent-agree", timeout: 30)
    }
}

func waitUntil(_ seconds: TimeInterval, _ condition: @escaping () -> Bool) -> Bool {
    let predicate = NSPredicate { _, _ in condition() }
    return XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: predicate, object: nil)], timeout: seconds) == .completed
}
