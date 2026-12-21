package app.nastavnik.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import app.nastavnik.math.MathSeg
import app.nastavnik.math.mathSegments

/**
 * Отображает математический текст с настоящими вертикальными дробями (`3/4` → числитель над знаменателем).
 * Если дробей в строке нет, рисует обычный [Text] без лишних накладных расходов.
 */
@Composable
fun MathText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val segs = remember(text) { mathSegments(text) }
    val hasFracs = remember(segs) { segs.any { it is MathSeg.Frac } }
    if (!hasFracs) {
        Text(text = text, modifier = modifier, style = style, color = color)
        return
    }

    val resolvedColor = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val baseSize = if (style.fontSize.isSpecified) style.fontSize else 16.sp
    val partStyle = style.copy(
        fontSize = baseSize * 0.8f,
        lineHeight = baseSize * 0.92f,
        color = resolvedColor,
    )

    val annotated = remember(segs) {
        buildAnnotatedString {
            var fracIdx = 0
            for (seg in segs) {
                when (seg) {
                    is MathSeg.Plain -> append(seg.text)
                    is MathSeg.Frac -> {
                        appendInlineContent("frac$fracIdx", "${seg.num}/${seg.den}")
                        fracIdx++
                    }
                }
            }
        }
    }

    val inlineContent = remember(segs, resolvedColor, partStyle) {
        val map = LinkedHashMap<String, InlineTextContent>()
        var fracIdx = 0
        for (seg in segs) {
            if (seg is MathSeg.Frac) {
                val maxLen = maxOf(seg.num.length, seg.den.length)
                val widthEm = (maxLen * 0.62f + 0.45f).em
                map["frac$fracIdx"] = InlineTextContent(
                    placeholder = Placeholder(
                        width = widthEm,
                        height = 2.15.em,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                    ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(seg.num, style = partStyle, maxLines = 1, softWrap = false)
                        Box(
                            Modifier
                                .fillMaxWidth(0.9f)
                                .height(1.5.dp)
                                .background(resolvedColor),
                        )
                        Text(seg.den, style = partStyle, maxLines = 1, softWrap = false)
                    }
                }
                fracIdx++
            }
        }
        map
    }

    Text(
        text = annotated,
        inlineContent = inlineContent,
        modifier = modifier,
        style = style,
        color = resolvedColor,
    )
}
