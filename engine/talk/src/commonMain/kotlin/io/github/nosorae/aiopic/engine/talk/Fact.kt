package io.github.nosorae.aiopic.engine.talk

import kotlin.time.Instant

/** 원어민이 기억하는 내 정보 한 줄(F22.2). [talkId] 는 뽑아낸 대화다. */
data class Fact(val text: String, val createdAt: Instant, val talkId: String, val id: Long = 0)
