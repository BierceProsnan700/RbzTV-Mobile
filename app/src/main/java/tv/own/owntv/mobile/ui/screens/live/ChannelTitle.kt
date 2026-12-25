package tv.own.owntv.mobile.ui.screens.live

import tv.own.owntv.core.live.ProviderTags

/**
 * A channel's name as the screens write it: "ESPN FHD H.265" and "ESPN ᴴᴰ" are both "ESPN". What the name
 * claims about the picture is left out, because the player's Sources says what was measured. Case, accents,
 * numbers, states and "+" stay; a name that is nothing but such marks keeps them.
 */
internal fun channelTitle(raw: String): String {
    val name = ProviderTags.parse(raw).name
    return ChannelGrouping.withoutQuality(name).ifEmpty { name }
}
