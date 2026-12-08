package com.shieldstream.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.ImdbRating
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

interface ImdbRatingLookup {
    val revision: StateFlow<Int>
    fun peek(item: CatalogItem): ImdbRating?
    suspend fun resolve(item: CatalogItem): ImdbRating?
}

object NoOpImdbRatingLookup : ImdbRatingLookup {
    override val revision: StateFlow<Int> = MutableStateFlow(0)
    override fun peek(item: CatalogItem): ImdbRating? = null
    override suspend fun resolve(item: CatalogItem): ImdbRating? = null
}

val LocalImdbRatingLookup = staticCompositionLocalOf<ImdbRatingLookup> { NoOpImdbRatingLookup }

private val ImdbYellow = Color(0xFFF5C518)
private val ImdbTagShape = RoundedCornerShape(2.dp)

@Composable
fun rememberImdbRating(item: CatalogItem, debounceMs: Long = 160L): ImdbRating? {
    val lookup = LocalImdbRatingLookup.current
    val immediate = item.imdbRating ?: lookup.peek(item)
    if (immediate != null && immediate.score > 0f) return immediate
    if (lookup === NoOpImdbRatingLookup) return null

    val rev by lookup.revision.collectAsState()
    val resolved by produceState<ImdbRating?>(
        initialValue = immediate,
        key1 = item.key,
        key2 = rev,
    ) {
        val current = item.imdbRating ?: lookup.peek(item)
        if (current != null && rev == 0) {
            value = current
            return@produceState
        }
        if (debounceMs > 0L) delay(debounceMs)
        value = lookup.resolve(item) ?: current
    }
    return resolved?.takeIf { it.score > 0f }
}

/**
 * Compact IMDb badge for poster cards. Uses a single translucent container without shadows, blur,
 * or extra graphics layers to keep lazy grid/row scrolling fast on low-power TV hardware.
 */
@Composable
fun ImdbPosterBadge(
    score: Float,
    modifier: Modifier = Modifier,
) {
    val formattedScore = remember(score, Lang.current) {
        String.format(Lang.locale, "%.1f", score)
    }
    Row(
        modifier = modifier
            .background(AppColors.PillScrim, AppShapes.Badge)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "IMDb",
            color = Color.Black,
            fontSize = 8.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .background(ImdbYellow, ImdbTagShape)
                .padding(horizontal = 3.dp, vertical = 0.5.dp),
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = formattedScore,
            color = Color.White,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun ImdbInlineRating(
    rating: ImdbRating,
    modifier: Modifier = Modifier,
    showVotes: Boolean = false,
    scoreStyle: TextStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
) {
    val formattedScore = remember(rating.score, Lang.current) {
        String.format(Lang.locale, "%.1f", rating.score)
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "IMDb",
            color = Color.Black,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier
                .background(ImdbYellow, AppShapes.Badge)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = formattedScore,
            color = Color.White,
            style = scoreStyle,
        )
        if (showVotes && rating.votes > 0) {
            Spacer(Modifier.width(5.dp))
            Text(
                text = "(${formatImdbVotes(rating.votes, Lang.locale)})",
                color = Color(0xFFB3B3B3),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

fun formatImdbVotes(votes: Int, locale: Locale): String = when {
    votes >= 1_000_000 -> String.format(locale, "%.1fM", votes / 1_000_000.0)
    votes >= 10_000 -> "${votes / 1_000}K"
    votes >= 1_000 -> String.format(locale, "%.1fK", votes / 1_000.0)
    else -> votes.toString()
}
