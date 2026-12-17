import XCTest

// 하단 탭 셋(대화, 실수, 설정)을 터치로 오가고, 설정 맨 위 내 원어민 줄이 열리는지 본다(F24.1, F24.2).
// 첫 실행처럼 비우고 가짜 Gemini 로 띄운다.
final class TabsUITests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = UITestLaunch.reset + UITestLaunch.fakeGemini
        app.launch()
    }

    func testThreeTabs() {
        app.passFirstLaunch()
        XCTAssertEqual(app.tabBars.buttons.allElementsBoundByIndex.map(\.label), ["대화", "실수", "설정"])
        XCTAssertTrue(app.tabBars.buttons["대화"].isSelected, "첫 탭이 대화가 아니다")
        XCTAssertTrue(app.staticTexts["오늘의 패턴"].waitForExistence(timeout: 10), "대화 탭이 보이지 않는다")
        attachScreenshot("대화 탭")

        app.tabBars.buttons["실수"].tap()
        XCTAssertTrue(app.staticTexts["실수"].waitForExistence(timeout: 10), "실수 탭이 보이지 않는다")
        attachScreenshot("실수 탭")

        app.tabBars.buttons["설정"].tap()
        app.tapTag("settings-partner")
        XCTAssertTrue(app.staticTexts["원어민에게 바라는 점"].waitForExistence(timeout: 10), "내 원어민 화면이 열리지 않는다")
        attachScreenshot("내 원어민")

        app.tabBars.buttons["대화"].tap()
        XCTAssertTrue(app.staticTexts["오늘의 패턴"].waitForExistence(timeout: 10), "대화 탭으로 돌아오지 않았다")
    }

    private func attachScreenshot(_ name: String) {
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
