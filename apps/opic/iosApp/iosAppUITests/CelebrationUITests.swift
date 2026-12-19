import XCTest

// 축하가 뜨는지 시뮬레이터에서 화면 터치로 본다(#158 묶음 6).
// 키를 저장하면 체크 둘레에 작은 축하가 보인다.
// 축하가 터지는 동안 장면을 여러 장 첨부로 남겨 움직임을 눈으로 본다.
final class CelebrationUITests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = UITestLaunch.reset + UITestLaunch.fakeGemini
        app.launch()
    }

    func testKeySavedShowsSmallCelebration() {
        let field = app.tag("key-field")
        XCTAssertTrue(field.waitForExistence(timeout: 30), "키 입력 화면이 보이지 않는다")
        app.tapTag("key-provider-gemini")
        field.tap()
        app.typeText("test-key")
        app.tapTag("key-submit")

        // 체크와 축하는 넘어가기 전 1.2초만 보여서 기다리지 않고 바로 장면을 이어 남긴다.
        burst("키 저장 축하", count: 8)
        XCTAssertTrue(app.tag("consent-agree").waitForExistence(timeout: 10), "축하 뒤 동의 화면으로 넘어가지 않았다")
    }

    /** 움직이는 동안 장면을 [count] 장 이어서 남긴다. 첨부 이름 끝의 번호 순서가 시간 순서다. */
    private func burst(_ name: String, count: Int) {
        for index in 0..<count {
            let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            shot.name = "\(name) \(index)"
            shot.lifetime = .keepAlways
            add(shot)
        }
    }
}
