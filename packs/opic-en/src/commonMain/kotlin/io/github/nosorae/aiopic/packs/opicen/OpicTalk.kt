package io.github.nosorae.aiopic.packs.opicen

import io.github.nosorae.aiopic.engine.talk.TalkProfile

/** 원어민 대화 지시 재료(F21.3, F21.4). 글은 `files/prompts/talk.md` 의 `# base` 와 `# keep-talking` 절이다. */
suspend fun talkProfile(): TalkProfile = talkProfile(PromptFile.parse(Res.readBytes("files/prompts/talk.md").decodeToString()))

/** 절이 하나라도 없으면 실패한다. */
internal fun talkProfile(file: PromptFile): TalkProfile {
    val sections = file.body.split(Regex("^# ", RegexOption.MULTILINE))
        .filter { it.isNotBlank() }
        .associate { it.substringBefore('\n').trim() to it.substringAfter('\n').trim() }
    return TalkProfile(base = sections.getValue("base"), keepTalking = sections.getValue("keep-talking"))
}
