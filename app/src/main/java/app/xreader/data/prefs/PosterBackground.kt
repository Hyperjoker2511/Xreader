package app.xreader.data.prefs

/**
 * Patch 3 (owner, 2026-12-23): the poster background — what
 * sits BEHIND a book's poster on its Details page (and behind
 * the Profile header, same system). One choice shape serves
 * three scopes: the set-for-all default, a per-book override,
 * and the Profile header. [DEFAULT] paints nothing of its
 * own, so an untouched install renders exactly as before.
 * Pure encode/decode/resolve — unit-tested on the JVM.
 */
enum class PosterBackgroundKind {
    /** The face's own designed background (no override). */
    DEFAULT,

    /** 1.9.1: the book's own poster, blurred, behind the
     * poster — the new default for books. */
    POSTER_BLUR,

    /** 1.9.1: Material 3 dynamic colour generated from
     * the poster's own seed colour. */
    DYNAMIC_M3,

    /** Pure black, for AMOLED. */
    AMOLED_BLACK,

    /** 1.9.1: violet on AMOLED black. */
    VIOLET_AMOLED,

    /** Plain white. */
    WHITE,

    /** The Material 3 surface of the active theme. */
    MATERIAL3,

    /** 1.9.1 gradients. */
    GRADIENT_VIOLET,
    GRADIENT_SUNSET,
    GRADIENT_OCEAN,

    /** The user's own photo (a file name in filesDir/backgrounds). */
    PHOTO
}

data class PosterBackgroundChoice(
    val kind: PosterBackgroundKind = PosterBackgroundKind.DEFAULT,
    /** File name inside filesDir/backgrounds; only for PHOTO. */
    val photoName: String? = null
) {
    val label: String
        get() = when (kind) {
            PosterBackgroundKind.DEFAULT -> "Default"
            PosterBackgroundKind.POSTER_BLUR -> "Poster blur"
            PosterBackgroundKind.DYNAMIC_M3 -> "Dynamic colour"
            PosterBackgroundKind.AMOLED_BLACK -> "AMOLED black"
            PosterBackgroundKind.VIOLET_AMOLED -> "Violet AMOLED"
            PosterBackgroundKind.WHITE -> "White"
            PosterBackgroundKind.MATERIAL3 -> "Material 3"
            PosterBackgroundKind.GRADIENT_VIOLET -> "Violet gradient"
            PosterBackgroundKind.GRADIENT_SUNSET -> "Sunset gradient"
            PosterBackgroundKind.GRADIENT_OCEAN -> "Ocean gradient"
            PosterBackgroundKind.PHOTO -> "Your photo"
        }

    /** One stored line: the kind name, plus `|photoName` for a
     * photo. A photo name is a bare file name — path separators
     * never survive [decode], so a stored value can never point
     * outside the backgrounds folder. */
    fun encode(): String = when (kind) {
        PosterBackgroundKind.PHOTO ->
            if (photoName.isNullOrBlank()) {
                PosterBackgroundKind.DEFAULT.name
            } else {
                "${kind.name}|$photoName"
            }
        else -> kind.name
    }

    companion object {
        val DEFAULT = PosterBackgroundChoice()

        fun decode(raw: String?): PosterBackgroundChoice {
            if (raw.isNullOrBlank()) return DEFAULT
            val kindName = raw.substringBefore('|').trim()
            val kind = PosterBackgroundKind.entries
                .firstOrNull { it.name == kindName } ?: return DEFAULT
            if (kind != PosterBackgroundKind.PHOTO) {
                return PosterBackgroundChoice(kind)
            }
            val name = raw.substringAfter('|', "")
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .trim()
            return if (name.isBlank() || name == "." || name == "..") {
                DEFAULT
            } else {
                PosterBackgroundChoice(kind, name)
            }
        }
    }
}

object PosterBackgroundLogic {

    /** Route sentinel: Customise opened for the Profile header
     * rather than a book (book ids are positive; -1 = no scope). */
    const val PROFILE_SCOPE_ID = -2L
    const val NO_SCOPE_ID = -1L

    /** A per-book override wins; a book with no override (or a
     * DEFAULT override, which is how "back to following the
     * set-for-all choice" is stored) follows the global. */
    fun resolve(
        perBook: PosterBackgroundChoice?,
        global: PosterBackgroundChoice
    ): PosterBackgroundChoice =
        if (perBook == null ||
            perBook.kind == PosterBackgroundKind.DEFAULT
        ) {
            global
        } else {
            perBook
        }

    /** Per-book overrides as one stored string:
     * `bookId=CHOICE;bookId=CHOICE`. DEFAULT entries are dropped
     * on encode (absence IS following the global), garbage lines
     * are dropped on decode — a corrupt value costs the
     * overrides, never a crash. */
    fun encodePerBook(map: Map<Long, PosterBackgroundChoice>): String =
        map.entries
            .filter { (id, choice) ->
                id > 0 && choice.kind != PosterBackgroundKind.DEFAULT
            }
            .sortedBy { it.key }
            .joinToString(";") { (id, choice) -> "$id=${choice.encode()}" }

    fun decodePerBook(raw: String?): Map<Long, PosterBackgroundChoice> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(';').mapNotNull { line ->
            val id = line.substringBefore('=').trim().toLongOrNull()
                ?: return@mapNotNull null
            if (id <= 0) return@mapNotNull null
            val choice = PosterBackgroundChoice.decode(
                line.substringAfter('=', "")
            )
            if (choice.kind == PosterBackgroundKind.DEFAULT) {
                null
            } else {
                id to choice
            }
        }.toMap()
    }

    /** The choice a scope shows as current in Customise. */
    fun currentForScope(
        scopeBookId: Long,
        global: PosterBackgroundChoice,
        perBook: Map<Long, PosterBackgroundChoice>,
        profile: PosterBackgroundChoice
    ): PosterBackgroundChoice = when {
        scopeBookId == PROFILE_SCOPE_ID -> profile
        scopeBookId > 0 -> resolve(perBook[scopeBookId], global)
        else -> global
    }
}
