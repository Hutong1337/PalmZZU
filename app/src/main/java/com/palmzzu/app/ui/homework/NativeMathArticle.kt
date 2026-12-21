package com.palmzzu.app.ui.homework

import android.content.Context
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable
import kotlin.math.roundToInt

/**
 * 原生公式渲染 PoC（JLaTeXMath-Android）：
 * - 用 Compose 原生排版轻量 Markdown，公式交给 JLatexMathDrawable 直接画到 Canvas；
 * - 不创建 WebView，也不依赖 KaTeX 资源；
 * - 由 [MathArticle] 在 `-PnativeMath=true`（BuildConfig.NATIVE_MATH）时调用，默认关闭；
 * - 公式渲染失败时回退显示 LaTeX 原文；含 CJK 的公式由 [MathArticle] 回退给 KaTeX。
 */
@Composable
internal fun NativeMathArticle(
    blocks: List<NativeMathBlock>,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 15f,
) {
    if (blocks.isEmpty()) return
    val color = LocalContentColor.current
    val bodyStyle = TextStyle(
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.75f).sp,
    )
    val headingStyle = TextStyle(
        fontSize = (fontSizeSp * 1.08f).sp,
        lineHeight = (fontSizeSp * 1.45f).sp,
        fontWeight = FontWeight.Bold,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            key(index) {
                when (block) {
                    is NativeMathBlock.Heading -> NativeInlineText(
                        inlines = block.inlines,
                        fontSizeSp = fontSizeSp * 1.08f,
                        color = color,
                        style = headingStyle,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )

                    is NativeMathBlock.Paragraph -> Column(Modifier.fillMaxWidth()) {
                        block.lines.forEach { line ->
                            NativeInlineText(
                                inlines = line,
                                fontSizeSp = fontSizeSp,
                                color = color,
                                style = bodyStyle,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    is NativeMathBlock.BulletList -> NativeBulletList(
                        items = block.items,
                        fontSizeSp = fontSizeSp,
                        color = color,
                        style = bodyStyle,
                    )

                    is NativeMathBlock.NumberedList -> NativeNumberedList(
                        start = block.start,
                        items = block.items,
                        fontSizeSp = fontSizeSp,
                        color = color,
                        style = bodyStyle,
                    )

                    is NativeMathBlock.DisplayFormula -> NativeDisplayFormula(
                        tex = block.tex,
                        fontSizeSp = fontSizeSp,
                        color = color,
                    )
                }
            }
        }
    }
}

@Composable
private fun NativeBulletList(
    items: List<List<NativeMathInline>>,
    fontSizeSp: Float,
    color: Color,
    style: TextStyle,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    text = "•",
                    style = style,
                    color = color,
                    modifier = Modifier.padding(start = 4.dp).width(16.dp),
                )
                NativeInlineText(
                    inlines = item,
                    fontSizeSp = fontSizeSp,
                    color = color,
                    style = style,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NativeNumberedList(
    start: Int,
    items: List<List<NativeMathInline>>,
    fontSizeSp: Float,
    color: Color,
    style: TextStyle,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEachIndexed { index, item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    text = "${start + index}.",
                    style = style,
                    color = color,
                    modifier = Modifier.widthIn(min = 22.dp).padding(start = 4.dp, end = 4.dp),
                )
                NativeInlineText(
                    inlines = item,
                    fontSizeSp = fontSizeSp,
                    color = color,
                    style = style,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NativeDisplayFormula(
    tex: String,
    fontSizeSp: Float,
    color: Color,
) {
    val density = LocalDensity.current
    val appContext = LocalContext.current.applicationContext
    val textSizePx = with(density) { (fontSizeSp * 1.08f).sp.toPx() }
    val colorArgb = color.toArgb()
    val drawable = remember(tex, textSizePx, colorArgb, appContext) {
        buildMathDrawable(appContext, tex, textSizePx, colorArgb)
    }
    if (drawable == null) {
        Text(
            text = rawFormula(tex, display = true),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            color = color,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * 1.4f).sp,
                textAlign = TextAlign.Center,
            ),
        )
        return
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        val intrinsicW = drawable.intrinsicWidth.coerceAtLeast(1)
        val intrinsicH = drawable.intrinsicHeight.coerceAtLeast(1)
        val maxWidthPx = if (constraints.hasBoundedWidth) {
            constraints.maxWidth.coerceAtLeast(1)
        } else {
            intrinsicW
        }
        val scale = (maxWidthPx.toFloat() / intrinsicW.toFloat()).coerceAtMost(1f)
        val widthPx = (intrinsicW * scale).roundToInt().coerceAtLeast(1)
        val heightPx = (intrinsicH * scale).roundToInt().coerceAtLeast(1)
        FormulaCanvas(
            drawable = drawable,
            modifier = Modifier.size(
                width = with(density) { widthPx.toDp() },
                height = with(density) { heightPx.toDp() },
            ),
        )
    }
}

@Composable
private fun NativeInlineText(
    inlines: List<NativeMathInline>,
    fontSizeSp: Float,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val appContext = LocalContext.current.applicationContext
    // JLaTeXMathDrawable 固定按 display style 建图标，字面比正文小一截；1.08 倍接近 KaTeX 1.05em 的观感。
    val textSizePx = with(density) { (fontSizeSp * 1.08f).sp.toPx() }
    val colorArgb = color.toArgb()
    val render = remember(inlines, textSizePx, colorArgb, appContext) {
        buildInlineRender(appContext, inlines, textSizePx, colorArgb, density)
    }
    Text(
        text = render.text,
        modifier = modifier,
        color = color,
        inlineContent = render.inlineContent,
        style = style,
    )
}

private data class NativeInlineRender(
    val text: AnnotatedString,
    val inlineContent: Map<String, InlineTextContent>,
)

private fun buildInlineRender(
    context: Context,
    inlines: List<NativeMathInline>,
    textSizePx: Float,
    colorArgb: Int,
    density: Density,
): NativeInlineRender {
    val inlineContent = LinkedHashMap<String, InlineTextContent>()
    var mathIndex = 0
    val builder = buildAnnotatedString {
        inlines.forEach { inline ->
            when (inline) {
                is NativeMathInline.PlainText -> {
                    if (inline.bold) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(inline.value)
                        pop()
                    } else {
                        append(inline.value)
                    }
                }

                is NativeMathInline.Formula -> {
                    val drawable = buildMathDrawable(context, inline.tex, textSizePx, colorArgb)
                    if (drawable == null || drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) {
                        append(rawFormula(inline.tex, inline.display))
                    } else {
                        val id = "palm-math-${mathIndex++}"
                        appendInlineContent(id, inline.tex)
                        val widthSp = with(density) { drawable.intrinsicWidth.toSp() }
                        val heightSp = with(density) { drawable.intrinsicHeight.toSp() }
                        inlineContent[id] = InlineTextContent(
                            Placeholder(
                                width = widthSp,
                                height = heightSp,
                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                            ),
                        ) { _ ->
                            FormulaCanvas(
                                drawable = drawable,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
    return NativeInlineRender(builder, inlineContent)
}

@Composable
private fun FormulaCanvas(
    drawable: JLatexMathDrawable,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        drawIntoCanvas { canvas ->
            drawable.setBounds(
                0,
                0,
                size.width.roundToInt().coerceAtLeast(1),
                size.height.roundToInt().coerceAtLeast(1),
            )
            drawable.draw(canvas.nativeCanvas)
        }
    }
}

private fun buildMathDrawable(
    context: Context,
    tex: String,
    textSizePx: Float,
    colorArgb: Int,
): JLatexMathDrawable? {
    val formula = tex.trim()
    if (formula.isEmpty()) return null
    return try {
        // AAR 自带 InitProvider 会初始化；这里再显式初始化一次，兼容多进程/测试环境。
        JLatexMathAndroid.init(context)
        JLatexMathDrawable.builder(formula)
            .textSize(textSizePx)
            .color(colorArgb)
            .build()
    } catch (e: Exception) {
        // 不记录公式正文，避免题面进入 logcat。
        Log.w("NativeMath", "formula build failed: ${e.javaClass.simpleName}")
        null
    } catch (e: LinkageError) {
        Log.w("NativeMath", "formula build failed: ${e.javaClass.simpleName}")
        null
    }
}

private fun rawFormula(tex: String, display: Boolean): String =
    if (display) "\$\$$tex\$\$" else "\$$tex\$"