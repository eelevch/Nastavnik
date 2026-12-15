package app.nastavnik.learn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverRepoTest {
    @Test
    fun allowsOnlyHttpsLabirintUrls() {
        assertTrue(CoverRepo.isAllowedCoverUrl("https://imo10.labirint.ru/books/924874/cover.jpg/363-0"))
        assertTrue(CoverRepo.isAllowedCoverUrl("https://www.labirint.ru/images/cover.jpg"))
        assertTrue(CoverRepo.isAllowedCoverUrl("https://labirint.ru/books/1/cover.jpg"))

        assertFalse(CoverRepo.isAllowedCoverUrl(""))
        assertFalse(CoverRepo.isAllowedCoverUrl("http://imo10.labirint.ru/books/924874/cover.jpg"))
        assertFalse(CoverRepo.isAllowedCoverUrl("https://evil-labirint.ru/books/1/cover.jpg"))
        assertFalse(CoverRepo.isAllowedCoverUrl("https://labirint.ru.evil.com/books/1/cover.jpg"))
        assertFalse(CoverRepo.isAllowedCoverUrl("file:///etc/passwd"))
        assertFalse(CoverRepo.isAllowedCoverUrl("javascript:alert(1)"))
    }
}
