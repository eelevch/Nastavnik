package app.nastavnik.ui.mass

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.app
import app.nastavnik.program.CatalogTextbook
import app.nastavnik.program.SchoolSubject

/**
 * Обложка учебника (пропорция 0.72, спокойная книжная геометрия без 3D-губы):
 * 1) Собственное фото ученика — наивысший приоритет;
 * 2) Реальная обложка ФПУ (кэшированная по HTTPS с `*.labirint.ru`);
 * 3) Аккуратная типографическая обложка с цветом предмета, корешком, классом и фамилией автора.
 */
@Composable
fun TextbookCover(
    subject: SchoolSubject,
    book: CatalogTextbook?,
    grade: Int,
    modifier: Modifier = Modifier,
    experimental: Boolean = false,
    compact: Boolean = false,
    useUserCover: Boolean = true,
) {
    val context = LocalContext.current
    val host = context.app
    val mc = MassColors.current
    val revision by host.covers.revision.collectAsStateWithLifecycle()

    val bookId = if (experimental) "" else book?.id.orEmpty()
    val coverUrl = if (experimental) "" else book?.coverUrl.orEmpty()

    val bitmap by produceState<Bitmap?>(
        initialValue = null,
        subject.id,
        bookId,
        coverUrl,
        revision,
        useUserCover,
    ) {
        value = host.covers.load(
            subjectId = subject.id,
            bookId = bookId,
            coverUrl = coverUrl,
            useUserCover = useUserCover,
        )
    }

    val radius = if (compact) 6.dp else 10.dp
    val shape = RoundedCornerShape(radius)
    val baseColor = SubjectStyle.color(subject)

    Box(
        modifier = modifier
            .aspectRatio(0.72f)
            .clip(shape)
            .background(baseColor)
            .border(1.dp, mc.lineStrong.copy(alpha = 0.7f), shape),
    ) {
        if (bitmap != null) {
            val img = remember(bitmap) { bitmap!!.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = book?.title ?: subject.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(if (compact) 2.dp else 4.dp)
                    .background(Color.Black.copy(alpha = 0.12f))
                    .align(Alignment.CenterStart),
            )
        } else {
            GeneratedTextbookCover(
                subject = subject,
                book = book,
                grade = grade,
                experimental = experimental,
                compact = compact,
                shape = shape,
                baseColor = baseColor,
            )
        }
    }
}

@Composable
private fun GeneratedTextbookCover(
    subject: SchoolSubject,
    book: CatalogTextbook?,
    grade: Int,
    experimental: Boolean,
    compact: Boolean,
    shape: RoundedCornerShape,
    baseColor: Color,
) {
    val gradeText = when {
        book != null -> book.gradeLabel
        grade in 1..11 -> "$grade кл."
        grade == 12 -> "Вуз"
        else -> ""
    }
    val authorText = when {
        experimental -> "Своя"
        book != null -> book.firstAuthorSurname
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(baseColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(if (compact) 3.dp else 5.dp)
                .background(Color.White.copy(alpha = 0.22f))
                .align(Alignment.CenterStart),
        )

        if (compact) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 5.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = gradeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                )
                Text(
                    text = SubjectStyle.glyph(subject),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White,
                    maxLines = 1,
                )
                Text(
                    text = authorText.ifBlank { SubjectStyle.shelfTitle(subject) },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 11.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (gradeText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.18f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = gradeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    val glyph = SubjectStyle.glyph(subject)
                    Text(
                        text = glyph,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = if (glyph.length >= 4) 21.sp else 26.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = SubjectStyle.shelfTitle(subject),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (authorText.isNotBlank()) {
                        Text(
                            text = authorText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Spacer(Modifier.height(2.dp))
                    }
                }
            }
        }
    }
}
