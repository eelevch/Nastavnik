package app.nastavnik.ui

import app.nastavnik.ui.learn.isAllowedSberWebUrl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewPolicyTest {

    @Test
    fun sberWebViewAllowsOnlyHttpsSberDomains() {
        assertTrue(isAllowedSberWebUrl("https://developers.sber.ru/studio/"))
        assertTrue(isAllowedSberWebUrl("https://id.sber.ru/auth"))
        assertTrue(isAllowedSberWebUrl("https://online.sberbank.ru/CSAFront/index.do"))
        assertTrue(isAllowedSberWebUrl("https://giga.chat/auth"))

        // Блокируем открытый HTTP и сторонние хосты (включая browser_fallback_url для intent://).
        assertFalse(isAllowedSberWebUrl("http://developers.sber.ru/studio/"))
        assertFalse(isAllowedSberWebUrl("https://evil.example/phish"))
        assertFalse(isAllowedSberWebUrl("https://developers.sber.ru.evil.example/"))
        assertFalse(isAllowedSberWebUrl("javascript:alert(1)"))
        assertFalse(isAllowedSberWebUrl("file:///etc/passwd"))
        assertFalse(isAllowedSberWebUrl(null))
    }

    @Test
    fun lksWebViewAllowsOnlyHttpsSiriusAndYandexCaptchaDomains() {
        assertTrue(isAllowedLksWebUrl("https://lks.siriusuniversity.ru/login"))
        assertTrue(isAllowedLksWebUrl("https://sso.siriusuniversity.ru/auth"))
        assertTrue(isAllowedLksWebUrl("https://smartcaptcha.yandexcloud.net/captcha"))

        // Открытый HTTP и сторонние сайты никогда не грузятся во встроенном WebView ЛКС.
        assertFalse(isAllowedLksWebUrl("http://lks.siriusuniversity.ru/login"))
        assertFalse(isAllowedLksWebUrl("https://evil.example/lks"))
        assertFalse(isAllowedLksWebUrl("https://lks.siriusuniversity.ru.evil.example/"))
        assertFalse(isAllowedLksWebUrl("javascript:alert(1)"))
        assertFalse(isAllowedLksWebUrl(null))
    }
}
