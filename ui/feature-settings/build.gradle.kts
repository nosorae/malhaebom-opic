plugins {
    alias(libs.plugins.aiopicUiFeature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // 검증된 모델 목록(ModelCatalog)과 기본 모델로 돌리는 규칙(choose)을 쓴다.
            // 틀림 표시 내보내기도 답변과 표시 타입을 그대로 읽는다(F8.3).
            implementation(project(":engine:answer"))
            // 키를 넣을 수 있는 제공사 목록(KeyProvider)과 음성 전송 동의를 온보딩 화면과 같이 쓴다.
            implementation(project(":ui:feature-onboarding"))
            implementation(project(":libs:keyvault"))
            // 복습 양(ReviewAmount)과 알림 시각(LocalTime)을 복습 엔진과 같은 타입으로 둔다(F19.1).
            implementation(project(":engine:review"))
        }
        // 복사 완료 체크가 동작 줄이기에서 멈춰 있는지 화면을 띄워 프레임을 비교한다.
        getByName("androidHostTest").dependencies {
            implementation(libs.compose.uiTestJunit4)
            implementation(libs.compose.uiTestManifest)
        }
    }
}
