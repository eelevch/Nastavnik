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
 * Обложка учебника (пропорция 0.72, тактильная нижняя грань 4.dp):
 * 1) Собственное фото ученика (если сделано) — наивысший приоритет;
 * 2) Реальная обложка ФПУ (кэшированная по HTTPS с `*.labirint.ru`);
 * 3) Аккуратная стилизованная обложка с цветом предмета, корешком, классом и фамилией автора.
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

    val radius = if (compact) 8.dp else 12.dp
    val lip = if (compact) 2.dp else 4.dp
    val shape = RoundedCornerShape(radius)
    val baseColor = SubjectStyle.color(subject)
    val edgeColor = SubjectStyle.edgeColor(subject)

    Box(
        modifier = modifier
            .aspectRatio(0.72f)
            .clip(shape)
            .background(edgeColor)
            .padding(bottom = lip),
    ) {
        if (bitmap != null) {
            val img = remember(bitmap) { bitmap!!.asImageBitmap() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(baseColor)
                    .border(if (compact) 1.dp else 1.5.dp, Color.Black.copy(alpha = 0.10f), shape),
            ) {
                Image(
                    bitmap = img,
                    contentDescription = book?.title ?: subject.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                // Лёгкий световой корешок книги слева для объёма
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(if (compact) 3.dp else 5.dp)
                        .background(Color.Black.copy(alpha = 0.14f))
                        .align(Alignment.CenterStart),
                )
            }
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
        // Левый светлый корешок (6.dp)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(if (compact) 4.dp else 6.dp)
                .background(Color.White.copy(alpha = 0.24f))
                .align(Alignment.CenterStart),
        )

        if (compact) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = gradeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                )
                Text(
                    text = SubjectStyle.glyph(subject),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                    ),
                    color = Color.White,
                    maxLines = 1,
                )
                Text(
                    text = authorText.ifBlank { subject.shortTitle },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontWeight = FontWeight.SemiBold,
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
                // Верхний шильдик класса
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (gradeText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = gradeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Крупный типографический глиф предмета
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
                            fontSize = if (glyph.length >= 4) 22.sp else 28.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                    )
                }

                // Нижняя подпись предмета и автора
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = subject.shortTitle,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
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
                            color = Color.White.copy(alpha = 0.86f),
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
