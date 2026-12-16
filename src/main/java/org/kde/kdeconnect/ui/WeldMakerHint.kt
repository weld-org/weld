package org.kde.kdeconnect.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.preference.PreferenceManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.kde.kdeconnect_tp.BuildConfig
import org.kde.kdeconnect_tp.R

/**
 * Now and then - rarely - the developer's face pops into the end of the Auto sync card with
 * "Made by Marco" beside it, and goes again after a few seconds. A tap on it opens About (the
 * website and Donate are there). Never in the first [FIRST_DAYS] days, at most once every
 * [EVERY_DAYS] days, only while sync is working; once tapped (or Donate tapped) it keeps away
 * for [AFTER_TAP_DAYS] days.
 */
object WeldMakerHint {
    private const val KEY_LAST = "weld_maker_hint_last"
    private const val KEY_TAPPED = "weld_maker_hint_tapped"
    /** Debug builds only: set to true (adb, run-as) to see it on the next opening of Devices. */
    private const val KEY_FORCE = "weld_maker_hint_force"
    private const val DAY = 24L * 60 * 60 * 1000
    private const val FIRST_DAYS = 14
    private const val EVERY_DAYS = 30
    private const val AFTER_TAP_DAYS = 180
    /** How long it stays (time to read it: the same at any animation speed). */
    private const val STAY_MS = 6000L

    /** Once a run of the app at most, whatever the dates say. */
    private var shownThisRun = false

    private fun prefs(context: Context) = PreferenceManager.getDefaultSharedPreferences(context)

    private fun due(context: Context): Boolean {
        val prefs = prefs(context)
        if (BuildConfig.DEBUG && prefs.getBoolean(KEY_FORCE, false)) {
            prefs.edit().remove(KEY_FORCE).apply()
            return true
        }
        val now = System.currentTimeMillis()
        val installed = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }.getOrDefault(now)
        if (now - installed < FIRST_DAYS * DAY) return false
        if (now - prefs.getLong(KEY_LAST, 0L) < EVERY_DAYS * DAY) return false
        val tapped = prefs.getLong(KEY_TAPPED, 0L)
        return tapped == 0L || now - tapped >= AFTER_TAP_DAYS * DAY
    }

    /** The developer was looked up (the hint or About's Donate tapped): no hint for a long while. */
    fun tapped(context: Context) = prefs(context).edit().putLong(KEY_TAPPED, System.currentTimeMillis()).apply()

    /**
     * The hint, for the end of the Auto sync card. [working]: sync is on and working - only then
     * does it come (never over a problem being shown).
     */
    @Composable
    fun Hint(working: Boolean, compact: Boolean, modifier: Modifier = Modifier) {
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var shown by remember { mutableStateOf(false) }
        var caption by remember { mutableStateOf(false) }
        val pop = remember { Animatable(0f) }
        val ring = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val animate = remember { WeldSettings.isAnimationsEnabled(context) }
        val scale = remember { WeldSettings.animationScale(context) }
        fun ms(fast: Int) = (fast * scale).toInt()

        suspend fun goAway() {
            if (animate) {
                caption = false
                delay(ms(220).toLong())
                pop.animateTo(0f, tween(ms(220), easing = FastOutLinearInEasing))
            } else {
                caption = false
                pop.snapTo(0f)
            }
            shown = false
        }

        LaunchedEffect(working) {
            if (!working || shownThisRun) return@LaunchedEffect
            // Only once the page is really in front (not kept hidden behind another tab), and
            // after a moment, when the page has settled.
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            delay(1500)
            if (shownThisRun || !due(context)) return@LaunchedEffect
            shownThisRun = true
            prefs(context).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
            shown = true
            if (animate) {
                // Pops in with a little overshoot, a ring spreading out from it twice, and the
                // caption sliding out from behind it.
                launch { pop.animateTo(1f, tween(ms(420), easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f))) }
                delay(ms(260).toLong())
                caption = true
                repeat(2) {
                    ring.snapTo(0f)
                    ring.animateTo(1f, tween(ms(900), easing = LinearOutSlowInEasing))
                }
                delay((STAY_MS - ms(260 + 1800)).coerceAtLeast(0))
            } else {
                pop.snapTo(1f)
                caption = true
                delay(STAY_MS)
            }
            goAway()
        }

        if (!shown) return
        val colors = MaterialTheme.colorScheme
        val name = stringResource(R.string.weld_about_developer_name)
        val size = if (compact) 32.dp else 40.dp
        val open = {
            tapped(context)
            scope.launch { goAway() }
            generateSequence(context) { (it as? ContextWrapper)?.baseContext }
                .filterIsInstance<org.kde.kdeconnect.ui.MainActivity>().firstOrNull()?.openAbout()
            Unit
        }
        Row(modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                caption,
                enter = if (animate) expandHorizontally(tween(ms(280)), expandFrom = Alignment.End) + fadeIn(tween(ms(280))) else fadeIn(tween(0)),
                exit = if (animate) shrinkHorizontally(tween(ms(220)), shrinkTowards = Alignment.End) + fadeOut(tween(ms(160))) else fadeOut(tween(0)),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colors.surfaceContainerHighest,
                    modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).clickable(onClick = open),
                ) {
                    Text(
                        stringResource(R.string.weld_maker_hint, name),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            val ringColor = colors.primary
            Box(
                Modifier
                    .size(size)
                    .drawBehind {
                        val t = ring.value
                        if (t > 0f && t < 1f) {
                            drawCircle(
                                ringColor.copy(alpha = 0.6f * (1f - t)),
                                radius = size.toPx() / 2 * (1f + 0.55f * t),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }
                    .graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                        alpha = pop.value.coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .border(1.5.dp, colors.primary, CircleShape)
                    .background(colors.primaryContainer)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.weld_maker_hint_open), onClick = open),
            ) {
                Image(
                    painterResource(R.drawable.weld_developer_photo),
                    contentDescription = stringResource(R.string.weld_maker_hint, name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(size),
                )
            }
        }
    }
}
