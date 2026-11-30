package com.kinderman.pudinzinho.core

data class OrpheusVoiceReference(
    val transcript: String,
    val audioTokens: String,
)

class SnacCodebookFrames(
    val codes0: LongArray,
    val codes1: LongArray,
    val codes2: LongArray,
)

/**
 * Pure JVM framing, prompt construction and SNAC codebook layout for Orpheus-TTS.
 *
 * Special tokens in Canopy Labs Orpheus Llama-3B vocabulary:
 * - `<custom_token_1>` (128257): start_of_speech
 * - `<custom_token_2>` (128258): end_of_speech
 * - `<custom_token_3>` (128259): start_of_human
 * - `<custom_token_4>` (128260): end_of_human
 * - `<custom_token_5>` (128261): start_of_ai
 * - `<custom_token_6>` (128262): end_of_ai
 */
object OrpheusCodec {
    private const val CUSTOM_TOKEN_OFFSET = 10
    private const val CODEBOOK_SIZE = 4096
    private const val TOKENS_PER_FRAME = 7
    private val customTokenRegex = Regex("<custom_token_(\\d+)>")

    const val START_OF_SPEECH = "<custom_token_1>"
    const val END_OF_SPEECH = "<custom_token_2>"
    const val START_OF_HUMAN = "<custom_token_3>"
    const val END_OF_HUMAN = "<custom_token_4>"
    const val START_OF_AI = "<custom_token_5>"
    const val END_OF_AI = "<custom_token_6>"
    const val BEGIN_OF_TEXT = "<|begin_of_text|>"
    const val END_OF_TURN = "<|eot_id|>"

    /** Builds a zero-shot voice-cloning prompt conditioning Orpheus on a baked-in speaker turn. */
    fun buildZeroShotPrompt(targetText: String, reference: OrpheusVoiceReference): String {
        val cleanRef = reference.transcript.trim()
        val cleanTarget = targetText.trim()
        return buildString(cleanRef.length + reference.audioTokens.length + cleanTarget.length + 160) {
            append(START_OF_HUMAN).append(BEGIN_OF_TEXT).append(cleanRef).append(END_OF_TURN)
            append(END_OF_HUMAN).append(START_OF_AI).append(START_OF_SPEECH)
            append(reference.audioTokens.trim())
            append(END_OF_SPEECH).append(END_OF_AI)
            append(START_OF_HUMAN).append(BEGIN_OF_TEXT).append(cleanTarget).append(END_OF_TURN)
            append(END_OF_HUMAN).append(START_OF_AI).append(START_OF_SPEECH)
        }
    }

    /** Builds a standard preset-voice prompt (e.g. `tara`, `leo`, `mia`) for fine-tuned Orpheus checkpoints. */
    fun buildPresetPrompt(targetText: String, voiceName: String): String {
        val cleanTarget = targetText.trim()
        val speakerPrefix = if (voiceName.isBlank()) "" else "${voiceName.trim()}: "
        return "$START_OF_HUMAN$BEGIN_OF_TEXT$speakerPrefix$cleanTarget$END_OF_TURN$END_OF_HUMAN$START_OF_AI$START_OF_SPEECH"
    }

    /** Extracts sequential SNAC codebook indices `[0, 4095]` from generated `<custom_token_N>` output, stopping at `<custom_token_2>`. */
    fun extractAudioCodes(generatedText: String): List<Int> {
        val stopIndex = generatedText.indexOf(END_OF_SPEECH)
        val slice = if (stopIndex >= 0) generatedText.substring(0, stopIndex) else generatedText
        val codes = ArrayList<Int>(slice.length / 18)
        var frameSlot = 0
        for (match in customTokenRegex.findAll(slice)) {
            val number = match.groupValues[1].toIntOrNull() ?: continue
            if (number < CUSTOM_TOKEN_OFFSET) continue
            val code = number - CUSTOM_TOKEN_OFFSET - ((frameSlot % TOKENS_PER_FRAME) * CODEBOOK_SIZE)
            if (code in 0 until CODEBOOK_SIZE) {
                codes.add(code)
                frameSlot++
            }
        }
        return codes
    }

    /** Extracts raw `<custom_token_N>` numbers (`N >= 10`) for native zero-shot prompt construction. */
    fun parseCustomTokenNumbers(audioTokens: String): IntArray {
        val nums = ArrayList<Int>(audioTokens.length / 18)
        for (match in customTokenRegex.findAll(audioTokens)) {
            val number = match.groupValues[1].toIntOrNull() ?: continue
            if (number >= CUSTOM_TOKEN_OFFSET) nums.add(number)
        }
        return nums.toIntArray()
    }

    /** Unpacks flattened 7-token-per-frame Orpheus codes into SNAC's 3 hierarchical codebook tensors (`[1, N]`, `[1, 2N]`, `[1, 4N]`). */
    fun unpackSnacFrames(codes: List<Int>): SnacCodebookFrames? {
        val numFrames = codes.size / TOKENS_PER_FRAME
        if (numFrames <= 0) return null
        val c0 = LongArray(numFrames)
        val c1 = LongArray(numFrames * 2)
        val c2 = LongArray(numFrames * 4)
        for (f in 0 until numFrames) {
            val base = f * TOKENS_PER_FRAME
            for (k in 0 until TOKENS_PER_FRAME) {
                val v = codes[base + k]
                if (v < 0 || v >= CODEBOOK_SIZE) return null
            }
            c0[f] = codes[base].toLong()
            c1[f * 2] = codes[base + 1].toLong()
            c1[f * 2 + 1] = codes[base + 4].toLong()
            c2[f * 4] = codes[base + 2].toLong()
            c2[f * 4 + 1] = codes[base + 3].toLong()
            c2[f * 4 + 2] = codes[base + 5].toLong()
            c2[f * 4 + 3] = codes[base + 6].toLong()
        }
        return SnacCodebookFrames(c0, c1, c2)
    }

    /** Packs SNAC encoder codebook outputs (`[N]`, `[2N]`, `[4N]`) into Orpheus `<custom_token_N>` prompt string. */
    fun packSnacFramesToCustomTokens(codes0: LongArray, codes1: LongArray, codes2: LongArray): String {
        val numFrames = codes0.size
        require(codes1.size >= numFrames * 2 && codes2.size >= numFrames * 4) {
            "Invalid SNAC codebook frame lengths"
        }
        val sb = StringBuilder(numFrames * TOKENS_PER_FRAME * 20)
        for (f in 0 until numFrames) {
            val frame = intArrayOf(
                codes0[f].toInt(),
                codes1[f * 2].toInt(),
                codes2[f * 4].toInt(),
                codes2[f * 4 + 1].toInt(),
                codes1[f * 2 + 1].toInt(),
                codes2[f * 4 + 2].toInt(),
                codes2[f * 4 + 3].toInt(),
            )
            for (slot in 0 until TOKENS_PER_FRAME) {
                val c = frame[slot].coerceIn(0, CODEBOOK_SIZE - 1)
                val tokenNum = CUSTOM_TOKEN_OFFSET + (slot * CODEBOOK_SIZE) + c
                sb.append("<custom_token_").append(tokenNum).append('>')
            }
        }
        return sb.toString()
    }
}
