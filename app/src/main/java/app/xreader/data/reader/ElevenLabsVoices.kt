package app.xreader.data.reader

/**
 * The ElevenLabs premade voices offered in Settings → Text to
 * speech (code 133, 2026-12-01). A short, deliberately plain
 * list — the well-known premade voices a key holder can use
 * without creating anything in their ElevenLabs account. The
 * ids are ElevenLabs' public premade voice ids.
 */
object ElevenLabsVoices {

    data class Voice(val id: String, val name: String, val note: String)

    val ALL: List<Voice> = listOf(
        Voice("21m00Tcm4TlvDq8ikWAM", "Rachel", "Calm narration"),
        Voice("pNInz6obpgDQGcFmaJgB", "Adam", "Deep, steady narration"),
        Voice("EXAVITQu4vr4xnSDxMaL", "Sarah", "Soft, young voice"),
        Voice("ErXwobaYiN019PkySvjV", "Antoni", "Warm, well-rounded"),
        Voice("MF3mGyEYCl7XYWbV9V6O", "Elli", "Young, gentle voice"),
        Voice("TxGEqnHWrfWFTfGW9XjX", "Josh", "Deep, casual voice"),
        Voice("VR6AewLTigWG4xSOukaG", "Arnold", "Crisp, firm voice"),
        Voice("yoZ06aMxZJJ28mfd3POQ", "Sam", "Regular, neutral voice"),
        Voice("29vD33N1CtxCmqQRPOHJ", "Drew", "Smooth, confident"),
        Voice("2EiwWnXFnvU5JabPnv8n", "Clyde", "Warm character voice"),
        Voice("5Q0t7uMcjvnagumLfvZi", "Paul", "Ground reporter tone"),
        Voice("AZnzlk1XvdvUeBnXmlld", "Domi", "Strong, expressive"),
        Voice("CYw3kZ02Hs0563khs1Fj", "Dave", "Conversational"),
        Voice("D38z5RcWu1voky8WS1ja", "Fin", "Older, steady voice")
    )

    const val DEFAULT_ID = "21m00Tcm4TlvDq8ikWAM"

    fun byId(id: String): Voice? = ALL.firstOrNull { it.id == id }

    fun nameFor(id: String): String = byId(id)?.name ?: "Rachel"
}
