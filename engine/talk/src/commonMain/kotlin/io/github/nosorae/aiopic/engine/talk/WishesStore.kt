package io.github.nosorae.aiopic.engine.talk

/** 바라는 점의 처음 값(F22.1). 사용자가 읽고 고치는 글이라 한국어다. */
const val DEFAULT_WISHES = "친구처럼 편하게 말해 줘. 내 말을 더 끌어내 줘. 내가 한국말이나 어색한 표현을 쓰면 자연스러운 영어로 짧게 알려 주고 다시 말해 보게 해 줘."

/** 원어민에게 바라는 점 글 하나(F22.1). 앱 설정 저장소가 구현한다. */
interface WishesStore {
    suspend fun wishes(): String

    suspend fun saveWishes(text: String)
}
