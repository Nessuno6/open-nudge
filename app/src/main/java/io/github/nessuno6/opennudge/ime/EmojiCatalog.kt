package io.github.nessuno6.opennudge.ime

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class EmojiCategory(
    val id: String,
    val label: String,
    val badge: String,
    val emojis: List<String>,
)

/**
 * Curated Unicode Emoji + Kaomoji + Symbol catalog for OpenNudge's native Samsung One UI 9 Emoji drawer.
 * Persists recently used emojis in SharedPreferences (100% local).
 */
internal object EmojiCatalog {

    private const val PREFS = "open_nudge_emoji_prefs"
    private const val KEY_RECENTS = "recent_emojis"
    private const val MAX_RECENTS = 32

    private val defaultRecents = listOf(
        "😀", "😂", "🥹", "😊", "😍", "🥰", "😘", "🤣",
        "👍", "❤️", "🔥", "✨", "🎉", "🙏", "😎", "🤔",
    )

    private val _recents = MutableStateFlow(defaultRecents)
    val recents: StateFlow<List<String>> = _recents.asStateFlow()

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RECENTS, null)
        if (!saved.isNullOrBlank()) {
            val parsed = saved.split("|").filter { it.isNotBlank() }
            if (parsed.isNotEmpty()) _recents.value = parsed.take(MAX_RECENTS)
        }
    }

    fun recordRecent(context: Context, emoji: String) {
        init(context)
        val next = (listOf(emoji) + _recents.value.filterNot { it == emoji }).take(MAX_RECENTS)
        _recents.value = next
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENTS, next.joinToString("|"))
            .apply()
    }

    val categories: List<EmojiCategory> = listOf(
        EmojiCategory(
            id = "smileys",
            label = "Smileys",
            badge = "☺",
            emojis = listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
                "🙂", "🙃", "🫠", "😉", "😊", "😇", "🥰", "😍",
                "🤩", "😘", "😗", "☺️", "😚", "😙", "🥲", "😋",
                "😛", "😜", "🤪", "😝", "🤑", "🤗", "🤭", "🫢",
                "🫣", "🤫", "🤔", "🫡", "🤐", "🤨", "😐", "😑",
                "😶", "🫥", "😶‍🌫️", "😏", "😒", "🙄", "😬", "😮‍💨",
                "🤥", "😌", "😔", "😪", "🤤", "😴", "😷", "🤒",
                "🤕", "🤢", "🤮", "🤧", "🥵", "🥶", "🥴", "😵",
                "🤯", "🤠", "🥳", "🥸", "😎", "🤓", "🧐", "😕",
                "🫤", "😟", "🙁", "☹️", "😮", "😯", "😲", "😳",
                "🥺", "🥹", "😦", "😧", "😨", "😰", "😥", "😢",
                "😭", "😱", "😖", "😣", "😞", "😓", "😩", "😫",
                "🥱", "😤", "😡", "😠", "🤬", "😈", "👿", "💀",
            ),
        ),
        EmojiCategory(
            id = "gestures",
            label = "Gestures",
            badge = "✋",
            emojis = listOf(
                "👋", "🤚", "🖐️", "✋", "🖖", "🫱", "🫲", "🫳",
                "🫴", "👌", "🤌", "🤏", "✌️", "🤞", "🫰", "🤟",
                "🤘", "🤙", "👈", "👉", "👆", "🖕", "👇", "☝️",
                "🫵", "👍", "👎", "✊", "👊", "🤛", "🤜", "👏",
                "🙌", "🫶", "👐", "🤲", "🤝", "🙏", "✍️", "💅",
                "💪", "🦾", "👀", "👁️", "🧠", "🫀", "🗣️", "🫂",
            ),
        ),
        EmojiCategory(
            id = "animals",
            label = "Animals",
            badge = "🐾",
            emojis = listOf(
                "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼",
                "🐻‍❄️", "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵",
                "🙈", "🙉", "🙊", "🐔", "🐧", "🐦", "🐤", "🦆",
                "🦅", "🦉", "🦇", "🐺", "🐗", "🐴", "🦄", "🐝",
                "🦋", "🐌", "🐞", "🐢", "🐍", "🦎", "🐙", "🦑",
                "🐬", "🐳", "🦈", "🌸", "🌹", "🌻", "🌿", "🍀",
            ),
        ),
        EmojiCategory(
            id = "food",
            label = "Food",
            badge = "🍕",
            emojis = listOf(
                "🍏", "🍎", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇",
                "🍓", "🫐", "🍒", "🍑", "🥭", "🍍", "🥥", "🥝",
                "🍅", "🥑", "🥦", "🌶️", "🌽", "🥕", "🧄", "🥔",
                "🥐", "🥖", "🥨", "🧀", "🥚", "🍳", "🥞", "🧇",
                "🥓", "🥩", "🍗", "🍔", "🍟", "🍕", "🌭", "🥪",
                "🌮", "🌯", "🍝", "🍜", "🍣", "🍤", "🍦", "🍰",
                "🎂", "🍪", "🍫", "🍩", "☕", "🍵", "🍺", "🍷",
                "🥂", "🍸", "🧃", "🧋", "🥤", "🍾", "🍽️", "🧁",
            ),
        ),
        EmojiCategory(
            id = "travel",
            label = "Travel",
            badge = "✈",
            emojis = listOf(
                "🏠", "🏡", "🏢", "🏥", "🏦", "🏨", "🏪", "🏫",
                "🏛️", "⛪", "🕌", "🗽", "🗼", "🏰", "🏟️", "🎡",
                "🚗", "🚕", "🚙", "🚌", "🚎", "🏎️", "🚓", "🚑",
                "🚒", "🚐", "🚚", "🚲", "🛵", "🏍️", "🚆", "🚇",
                "✈️", "🛫", "🛬", "🚀", "🛸", "⛵", "🚤", "🛳️",
                "🗺️", "🧭", "🏔️", "🏖️", "🌅", "🌆", "🌙", "☀️",
                "⭐", "🌟", "⚡", "🔥", "🌈", "☔", "❄️", "🌍",
            ),
        ),
        EmojiCategory(
            id = "activities",
            label = "Activities",
            badge = "⚽",
            emojis = listOf(
                "⚽", "🏀", "🏈", "⚾", "🎾", "🏐", "🏉", "🥏",
                "🎱", "🏓", "🏸", "🏒", "🥊", "🥋", "⛳", "⛸️",
                "🎿", "🏂", "🏋️", "🚴", "🏊", "🧘", "🎮", "🕹️",
                "🎲", "♟️", "🎯", "🎳", "🎬", "🎨", "🎤", "🎧",
                "🎼", "🎹", "🥁", "🎸", "🎺", "🎻", "🎉", "🎊",
                "🎈", "🎁", "🏆", "🥇", "🥈", "🥉", "🏅", "🎟️",
            ),
        ),
        EmojiCategory(
            id = "objects",
            label = "Objects",
            badge = "💡",
            emojis = listOf(
                "⌚", "📱", "💻", "⌨️", "🖥️", "🖨️", "🖱️", "💾",
                "💿", "📷", "📸", "📹", "🎥", "📞", "☎️", "📺",
                "📻", "⏰", "⏱️", "🔋", "🔌", "💡", "🔦", "🕯️",
                "💸", "💵", "💶", "💰", "💳", "💎", "⚖️", "🔧",
                "🔨", "⚙️", "🔒", "🔓", "🔑", "🗝️", "📦", "📫",
                "✉️", "📝", "📄", "📅", "📆", "📊", "📈", "📌",
                "📍", "📎", "✂️", "🗑️", "🔍", "🔎", "📚", "📖",
            ),
        ),
        EmojiCategory(
            id = "symbols",
            label = "Symbols",
            badge = "♥",
            emojis = listOf(
                "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
                "🤎", "💔", "❤️‍🔥", "💕", "💞", "💓", "💗", "💖",
                "💘", "💝", "💟", "☮️", "✝️", "☪️", "🕉️", "☯️",
                "✅", "☑️", "✔️", "❌", "❎", "➕", "➖", "➗",
                "✖️", "♾️", "‼️", "⁉️", "❓", "❔", "❕", "❗",
                "💯", "🔥", "✨", "💫", "💥", "💢", "💤", "💨",
                "🔴", "🟠", "🟡", "🟢", "🔵", "🟣", "⚫", "⚪",
            ),
        ),
    )

    val kaomoji: List<String> = listOf(
        "(ツ)", "¯\\_(ツ)_/¯", "(•‿•)", "(◕‿◕)", "(◠‿◠)", "(≧▽≦)",
        "(｡♥‿♥｡)", "(づ｡◕‿‿◕｡)づ", "ʕ•ᴥ•ʔ", "(ᵔᴥᵔ)", "(⌐■_■)", "(•_•)",
        "(¬_¬)", "(ಠ_ಠ)", "(╯°□°)╯︵ ┻━┻", "┬─┬ノ( º _ ºノ)", "(ಥ﹏ಥ)", "(T_T)",
        "(;_;)", "(>_<)", "(⊙_⊙)", "(°o°)", "(^_~)", "(o_O)",
        "♡(˃͈ દ ˂͈ ༶ )", "(*^▽^*)", "(✧ω✧)", "٩(ˊᗜˋ*)و", "(*￣3￣)╭", "( ´ ▽ ` )ﾉ",
    )

    val quickSymbols: List<String> = listOf(
        "★", "☆", "✦", "✧", "❖", "◈", "◇", "◆",
        "→", "←", "↑", "↓", "↔", "⇒", "⇐", "⇔",
        "•", "◦", "▪", "▫", "—", "–", "…", "·",
        "©", "®", "™", "§", "¶", "†", "‡", "°",
        "±", "×", "÷", "≈", "≠", "≤", "≥", "∞",
        "€", "£", "¥", "₩", "$", "¢", "‰", "№",
    )
}
