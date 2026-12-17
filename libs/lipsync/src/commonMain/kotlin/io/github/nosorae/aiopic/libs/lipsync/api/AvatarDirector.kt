package io.github.nosorae.aiopic.libs.lipsync.api

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration

/** 원어민이 지금 무엇을 하고 있나. 세션 상태에서 앱이 넘긴다. */
public enum class AvatarState { Idle, Listening, Thinking, Speaking }

/** VRM 1.0 감정 표정 이름과 같다. */
public enum class Emotion { Neutral, Happy, Relaxed, Surprised, Sad, Angry }

/**
 * 한 프레임에 캐릭터에 걸 값 전부. 렌더러는 [expressions] 를 VRM 표정 이름 그대로 걸고,
 * 머리는 head, neck 뼈에 나눠 걸고, 시선 [lookX], [lookY] 는 모델의 lookAt 방식(뼈 또는 표정)대로 건다. [breath] 는 chest 뼈에 건다.
 */
public data class AvatarPose(
    public val expressions: Map<String, Float>,
    /** 도 단위. 오른쪽으로 돌리기, 숙이기, 기울이기 */
    public val headYaw: Float,
    public val headPitch: Float,
    public val headRoll: Float,
    /** -1~1. 오른쪽, 위 */
    public val lookX: Float,
    public val lookY: Float,
    /** 0~1. 숨을 들이쉰 정도 */
    public val breath: Float,
)

/**
 * 입 모양 위에 사람 같은 움직임을 얹는다. 눈 깜빡임, 숨, 작은 시선 이동, 말할 때 강세에 맞춘 끄덕임,
 * 들을 때 맞장구 끄덕임, 생각할 때 시선 돌리기, 말 내용에 맞춘 감정 표정을 한 곳에서 정한다.
 * 시간과 난수는 주입받아 테스트에서 돌린다.
 */
public class AvatarDirector(
    private val random: Random = Random.Default,
) {
    private var now = 0.0
    private var state = AvatarState.Idle
    private var stateSince = 0.0

    // 깜빡임
    private var nextBlink = 1.5
    private var blinkStart = -10.0
    private var doubleBlinkAt = -10.0

    // 시선
    private var lookTarget = 0f to 0f
    private var look = 0f to 0f
    private var nextSaccade = 1.0

    // 끄덕임
    private var nodStart = -10.0
    private var nodDepth = 0f
    private var lastOpen = 0f
    private var quietSince = 0.0
    private var lastNod = -10.0

    // 감정
    private var emotion = Emotion.Neutral
    private var emotionPeak = 0f
    private var emotionSince = -10.0
    private val emotionLevel = FloatArray(Emotion.entries.size)

    // 듣기 맞장구
    private var userTalking = false
    private var userQuietSince = 0.0

    private val noiseSeed = random.nextDouble() * 1000

    /** 세션 상태가 바뀌면 부른다. 생각 중이면 시선을 비키고, 말을 마치면 입을 쉰다. */
    public fun setState(next: AvatarState) {
        if (next == state) return
        if (state == AvatarState.Speaking) blinkSoon()
        state = next
        stateSince = now
        if (next == AvatarState.Thinking) lookTarget = THINK_LOOK.random(random)
        if (next == AvatarState.Listening) lookTarget = 0f to 0f
    }

    /** 원어민이 말한 글(출력 자막) 조각. 문장 단위면 충분하다. 시각 정보가 없어서 받은 때부터 표정을 띄운다. */
    public fun onSpokenText(text: String) {
        val (e, w) = emotionOf(text)
        if (e != Emotion.Neutral) {
            emotion = e
            emotionPeak = w
            emotionSince = now
        }
        // 물음표로 끝나는 말은 고개를 살짝 기울이고 눈썹을 올린다. 렌더러가 따로 할 일은 없다.
        if (text.trimEnd().endsWith("?")) {
            emotion = if (emotion == Emotion.Neutral) Emotion.Surprised else emotion
            if (emotionPeak < 0.25f) emotionPeak = 0.25f
            emotionSince = now
            tiltUntil = now + 1.6
        }
    }

    /** 사용자 목소리 크기(0~1). 들을 때 사용자가 말을 잠깐 멈추면 맞장구로 끄덕인다. */
    public fun onUserLevel(level: Float) {
        val talking = level > 0.25f
        if (userTalking && !talking) userQuietSince = now
        userTalking = talking
    }

    private var tiltUntil = -10.0

    /** [dt] 만큼 시간을 보내고, 이번 프레임의 입 모양 [mouth] 위에 몸짓을 얹어 낸다. */
    public fun update(
        dt: Duration,
        mouth: Mouth,
    ): AvatarPose {
        val step = dt.inWholeMicroseconds / 1e6
        now += step

        val open = mouth.open
        speakingNods(open)
        listeningNods()

        // 깜빡임: 2~6초마다, 다섯 번에 한 번은 두 번 연달아. 감은 채 오래 있지 않게 0.13초로 끝낸다.
        if (now >= nextBlink) {
            blinkStart = now
            if (random.nextFloat() < 0.2f) doubleBlinkAt = now + 0.22
            nextBlink = now + 2.0 + random.nextDouble() * 4.0
        }
        if (doubleBlinkAt in (now - step)..now) blinkStart = now
        val blink = blinkCurve(now - blinkStart)

        // 시선: 1~3초마다 작게 옮긴다. 듣거나 말할 때는 사용자(가운데) 근처에 머문다.
        if (now >= nextSaccade) {
            lookTarget =
                when (state) {
                    AvatarState.Thinking -> lookTarget
                    else -> (random.nextFloat() - 0.5f) * 0.25f to (random.nextFloat() - 0.5f) * 0.15f
                }
            nextSaccade = now + 1.0 + random.nextDouble() * 2.0
        }
        look = approach(look.first, lookTarget.first, step, 0.05) to approach(look.second, lookTarget.second, step, 0.05)

        // 감정: 0.3초에 올라 1.5초 머문 뒤 3초에 걸쳐 내려간다. 말하는 중에는 입을 덮지 않게 0.6 까지만.
        val age = now - emotionSince
        val target =
            when {
                age < 0.3 -> emotionPeak * (age / 0.3).toFloat()
                age < 1.8 -> emotionPeak
                age < 4.8 -> emotionPeak * (1 - ((age - 1.8) / 3.0)).toFloat()
                else -> 0f
            }.let { if (open > 0.05f) min(it, 0.6f) else it }
        for (e in Emotion.entries) {
            val goal = if (e == emotion) target else 0f
            emotionLevel[e.ordinal] = approach(emotionLevel[e.ordinal], goal, step, 0.12)
        }
        if (age >= 4.8) emotion = Emotion.Neutral
        // 쉬고 있을 때는 아주 옅은 미소를 둔다. 무표정은 화난 것처럼 보인다.
        val restSmile = if (state == AvatarState.Speaking) 0f else 0.15f

        // 머리: 숨과 흔들림은 늘, 말할 때는 소리 크기만큼 조금 더 움직인다.
        val breath = (0.5 + 0.5 * sin(2 * PI * 0.25 * now)).toFloat()
        val energy = if (state == AvatarState.Speaking) 1f + open * 1.5f else 1f
        val yaw = noise(now * 0.3, 0.0) * 3f * energy + look.first * 6f
        val pitch = noise(now * 0.25, 11.0) * 2f * energy + nod() - look.second * 4f + breath * 0.6f
        val tilt = if (now < tiltUntil) 4f * smooth(min(1.0, (tiltUntil - now) / 0.4).toFloat()) else 0f
        val roll = noise(now * 0.2, 23.0) * 1.5f * energy + tilt

        // 눈을 감은 정도는 웃음 표정이 이미 눈을 접고 있으면 그만큼 덜 건다. 겹치면 눈이 파묻힌다.
        val happy = max(emotionLevel[Emotion.Happy.ordinal], restSmile)
        val expressions =
            linkedMapOf(
                "aa" to mouth.aa,
                "ih" to mouth.ih,
                "ou" to mouth.ou,
                "ee" to mouth.ee,
                "oh" to mouth.oh,
                "blink" to blink * (1f - happy * 0.5f),
                "happy" to happy,
                "relaxed" to emotionLevel[Emotion.Relaxed.ordinal],
                "surprised" to emotionLevel[Emotion.Surprised.ordinal],
                "sad" to emotionLevel[Emotion.Sad.ordinal],
                "angry" to emotionLevel[Emotion.Angry.ordinal],
            )
        return AvatarPose(expressions, yaw, pitch, roll, look.first, look.second, breath)
    }

    /**
     * 말하는 중 쉬었다가 다시 크게 여는 순간(말의 첫 강세)에 짧게 끄덕인다. 1.2초 안에 또 하지 않는다.
     * 깊이는 5-8도다. 2.5-4.5도는 상반신 화면에서 보이지 않았다.
     */
    private fun speakingNods(open: Float) {
        if (state != AvatarState.Speaking) return
        if (open < 0.05f) {
            if (lastOpen >= 0.05f) quietSince = now
        } else if (lastOpen < 0.05f && now - quietSince > 0.25 && now - lastNod > 1.2) {
            startNod(5f + random.nextFloat() * 3f)
        }
        lastOpen = open
    }

    /** 들을 때 사용자가 0.4초 넘게 멈추면 맞장구로 한 번 끄덕인다. 같은 멈춤에 두 번 하지 않는다. */
    private fun listeningNods() {
        if (state != AvatarState.Listening || userTalking) return
        val pause = now - userQuietSince
        if (pause in 0.4..1.5 && lastNod < userQuietSince) startNod(7f + random.nextFloat() * 3f)
    }

    private fun startNod(depth: Float) {
        nodStart = now
        nodDepth = depth
        lastNod = now
    }

    /**
     * 0.25초에 숙이고 0.5초에 걸쳐 돌아온다. 0.45초 동안 대칭으로 숙였다 돌아오면 상반신 화면에서 눈에 띄지 않았다.
     * 사람의 끄덕임도 내려갈 때가 빠르고 올라올 때가 느리다.
     */
    private fun nod(): Float {
        val t = now - nodStart
        return when {
            t < 0 || t > NOD_DOWN + NOD_UP -> 0f
            t < NOD_DOWN -> (sin(PI / 2 * t / NOD_DOWN) * nodDepth).toFloat()
            else -> ((0.5 + 0.5 * cos(PI * (t - NOD_DOWN) / NOD_UP)) * nodDepth).toFloat()
        }
    }

    private fun blinkSoon() {
        nextBlink = min(nextBlink, now + 0.15)
    }

    internal companion object {
        const val NOD_DOWN = 0.25
        const val NOD_UP = 0.5

        val THINK_LOOK = listOf(0.6f to 0.5f, -0.6f to 0.5f, 0.5f to -0.2f)

        /** 0.05초에 감고 0.08초에 뜬다. 뜨는 쪽이 느려야 자연스럽다. */
        fun blinkCurve(t: Double): Float = when {
            t < 0 -> 0f
            t < 0.05 -> (t / 0.05).toFloat()
            t < 0.13 -> 1f - ((t - 0.05) / 0.08).toFloat()
            else -> 0f
        }

        /** 말 조각에서 감정과 세기를 고른다. 원어민 지시문이 감정 낱말을 직접 쓰게 하지 않으므로 흔한 말버릇을 본다. */
        fun emotionOf(text: String): Pair<Emotion, Float> {
            val t = text.lowercase()

            fun has(vararg w: String) = w.any { t.contains(it) }
            return when {
                has("haha", "lol", "that's hilarious", "so funny") -> Emotion.Happy to 0.9f
                has("wow", "no way", "really?", "seriously?", "whoa", "oh!") -> Emotion.Surprised to 0.7f
                has("sorry", "that's too bad", "oh no", "unfortunately", "that sucks") -> Emotion.Sad to 0.5f
                has("great", "awesome", "amazing", "nice", "love", "perfect", "good job", "well done", "exactly") -> Emotion.Happy to 0.6f
                has("no worries", "take your time", "don't worry", "it's okay", "relax") -> Emotion.Relaxed to 0.6f
                has("ugh", "annoying", "frustrating") -> Emotion.Angry to 0.3f
                t.trimEnd().endsWith("!") -> Emotion.Happy to 0.4f
                else -> Emotion.Neutral to 0f
            }
        }

        fun approach(
            x: Float,
            target: Float,
            dt: Double,
            tau: Double,
        ): Float = x + (target - x) * (1 - exp(-dt / tau)).toFloat()

        fun smooth(x: Float): Float = x * x * (3 - 2 * x)
    }

    /** 부드러운 -1~1 값 잡음. 값 잡음 두 겹이라 난수 호출 없이 시간만으로 정해진다. */
    private fun noise(
        t: Double,
        offset: Double,
    ): Float {
        fun hash(i: Double): Double {
            val s = sin((i + noiseSeed + offset) * 127.1) * 43758.5453
            return (s - floor(s)) * 2 - 1
        }

        fun value(x: Double): Double {
            val i = floor(x)
            val f = x - i
            val u = f * f * (3 - 2 * f)
            return hash(i) * (1 - u) + hash(i + 1) * u
        }
        return (value(t) * 0.7 + value(t * 2.3) * 0.3).toFloat()
    }
}
