package io.github.nosorae.aiopic.packs.opicen

import io.github.nosorae.aiopic.engine.talk.TalkProfile

/**
 * 원어민 대화 지시 재료(F21.3, F21.4, F26.1). 글은 `files/prompts/talk.md` 의 `# base` 와 `# keep-talking` 절이고,
 * 핵심 패턴은 `files/prompts/patterns.md` 의 `- ` 줄이다. 세트를 바꾸려면 그 파일만 바꾼다.
 */
suspend fun talkProfile(): TalkProfile = talkProfile(
    PromptFile.parse(Res.readBytes("files/prompts/talk.md").decodeToString()),
    PromptFile.parse(Res.readBytes("files/prompts/patterns.md").decodeToString()),
)

/** 절이 하나라도 없으면 실패한다. */
internal fun talkProfile(file: PromptFile, patterns: PromptFile? = null): TalkProfile {
    val sections = file.body.split(Regex("^# ", RegexOption.MULTILINE))
        .filter { it.isNotBlank() }
        .associate { it.substringBefore('\n').trim() to it.substringAfter('\n').trim() }
    return TalkProfile(base = sections.getValue("base"), keepTalking = sections.getValue("keep-talking"), patterns = patterns?.let(::corePatterns).orEmpty())
}

/** `- ` 로 시작하는 줄이 패턴 하나다(F26.1). */
internal fun corePatterns(file: PromptFile): List<String> = file.body.lines().map { it.trim() }.filter { it.startsWith("- ") }.map { it.removePrefix("- ").trim() }
