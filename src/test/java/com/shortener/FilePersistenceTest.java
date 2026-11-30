package com.shortener; // Объявляем пакет тестов персистентного хранения данных приложения

import static org.junit.jupiter.api.Assertions.*; // Импортируем статические методы утверждений JUnit 5
import static org.mockito.Mockito.*; // Импортируем статические методы библиотеки Mockito
import java.io.ByteArrayInputStream; // Импортируем входной поток байтов в памяти для имитации консольного ввода
import java.io.ByteArrayOutputStream; // Импортируем выходной поток байтов в памяти для перехвата вывода консоли
import java.io.PrintStream; // Импортируем класс PrintStream для форматированного вывода текста
import java.nio.charset.StandardCharsets; // Импортируем стандартные кодировки символов для работы с UTF-8
import java.nio.file.Path; // Импортируем интерфейс Path для формирования путей к временным файлам теста
import java.time.Clock; // Импортируем класс Clock для передачи системного времени
import java.time.Duration; // Импортируем класс Duration для задания интервалов времени
import java.util.UUID; // Импортируем класс UUID для проверки идентификатора пользователя
import java.util.regex.Matcher; // Импортируем класс Matcher для извлечения данных из вывода консоли
import java.util.regex.Pattern; // Импортируем класс Pattern для компиляции регулярных выражений
import org.junit.jupiter.api.Test; // Импортируем аннотацию @Test для маркировки тестового метода JUnit 5
import org.junit.jupiter.api.io.TempDir; // Импортируем аннотацию @TempDir для автоматического создания и очистки временной папки теста
import com.shortener.config.AppConfig; // Импортируем класс конфигурации приложения
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки
import com.shortener.core.service.LinkService; // Импортируем доменную модель короткой ссылки
import com.shortener.core.service.NotificationListener; // Импортируем интерфейс слушателя событий уведомлений
import com.shortener.infra.Base62CodeGenerator; // Импортируем генератор коротких Base62-кодов
import com.shortener.infra.DesktopBrowserOpener; // Импортируем обертку для открытия ссылок в браузере
import com.shortener.infra.FileLinkRepository; // Импортируем файловый репозиторий ссылок
import com.shortener.infra.FileUserSessionStore; // Импортируем файловое хранилище UUID пользовательской сессии
import com.shortener.ui.ConsoleApp; // Импортируем класс консольного пользовательского интерфейса

// Объявляем класс тестирования сохранения и восстановления UUID и ссылок между перезапусками
class FilePersistenceTest {

    // Внедряем временную директорию, которая автоматически удалится после завершения теста
    @TempDir
    Path tempDir;

    // Объявляем тест проверки полного цикла сохранения и восстановления данных при перезапуске программы
    @Test
    void shouldPersistAndRestoreUserUuidAndLinksAcrossAppRestarts() {
        // Формируем путь к временному файлу базы данных ссылок
        Path linksFile = tempDir.resolve("links.db");
        // Формируем путь к временному файлу хранения UUID сессии
        Path uuidFile = tempDir.resolve("user.uuid");
        // Создаем тестовую конфигурацию приложения
        AppConfig config = new AppConfig("clck.ru", Duration.ofHours(24), Duration.ofSeconds(10), 3, 100, 7);
        // Создаем пустой слушатель уведомлений для данного теста
        NotificationListener noopNotifier = new NotificationListener() {
            // Игнорируем событие последнего разрешенного перехода
            @Override public void onLastClickUsed(ShortLink link) {}
            // Игнорируем событие достижения лимита переходов
            @Override public void onLinkLimitReached(ShortLink link) {}
            // Игнорируем событие истечения срока действия ссылки
            @Override public void onLinkExpired(ShortLink link) {}
        };
        // Создаем мок-объект открытия ссылок в браузере
        DesktopBrowserOpener mockBrowser = mock(DesktopBrowserOpener.class);

        // Инициализируем файловый репозиторий первой сессии
        FileLinkRepository repo1 = new FileLinkRepository(linksFile);
        // Инициализируем файловое хранилище UUID первой сессии
        FileUserSessionStore session1 = new FileUserSessionStore(uuidFile);
        // Собираем сервис первой сессии поверх файлового репозитория
        LinkService service1 = new LinkService(
                // Передаем файловый репозиторий первой сессии
                repo1,
                // Передаем генератор кодов
                new Base62CodeGenerator(config.codeLength()),
                // Передаем конфигурацию
                config,
                // Передаем системные часы UTC
                Clock.systemUTC(),
                // Передаем слушателя уведомлений
                noopNotifier);

        // Запускаем первую сессию консоли: вводим команду сокращения ссылки, затем лимит 5 и выходим
        String out1 = runCli(
                // Передаем сервис первой сессии
                service1,
                // Передаем мок браузера
                mockBrowser,
                // Передаем хранилище сессии
                session1,
                // Передаем команды создания ссылки с обязательным лимитом 5 и выхода
                "shorten https://baeldung.com\n5\nexit\n");

        // Ищем в выводе первой сессии сгенерированный UUID пользователя
        Matcher uuidMatcher = Pattern.compile("Сгенерирован ваш UUID: ([0-9a-fA-F-]{36})").matcher(out1);
        // Проверяем, что UUID был успешно сгенерирован
        assertTrue(uuidMatcher.find(), "В первой сессии должен сгенерироваться UUID");
        // Сохраняем сгенерированный UUID для проверки во второй сессии
        UUID savedUuid = UUID.fromString(uuidMatcher.group(1));

        // Ищем в выводе первой сессии созданную короткую ссылку
        Matcher linkMatcher = Pattern.compile("Короткая ссылка: (clck\\.ru/[A-Za-z0-9]+)").matcher(out1);
        // Проверяем, что короткая ссылка успешно создана
        assertTrue(linkMatcher.find(), "Должна быть создана короткая ссылка");
        // Извлекаем полный короткий URL
        String shortUrl = linkMatcher.group(1);

        // Выполняем два перехода по короткой ссылке в первой сессии и завершаем работу
        runCli(service1, mockBrowser, session1, "open " + shortUrl + "\nopen " + shortUrl + "\nexit\n");
        // Принудительно сохраняем все данные на диск перед имитацией перезапуска
        repo1.flush();

        // Инициализируем новый файловый репозиторий второй сессии поверх тех же файлов на диске
        FileLinkRepository repo2 = new FileLinkRepository(linksFile);
        // Инициализируем новое хранилище сессии поверх сохраненного файла user.uuid
        FileUserSessionStore session2 = new FileUserSessionStore(uuidFile);
        // Собираем новый экземпляр сервиса для второй сессии
        LinkService service2 = new LinkService(
                // Передаем загруженный файловый репозиторий
                repo2,
                // Передаем генератор кодов
                new Base62CodeGenerator(config.codeLength()),
                // Передаем конфигурацию
                config,
                // Передаем системные часы UTC
                Clock.systemUTC(),
                // Передаем слушателя уведомлений
                noopNotifier);

        // Запускаем вторую сессию консоли: проверяем список, меняем лимит от имени владельца и снова смотрим список
        String out2 = runCli(
                // Передаем сервис второй сессии
                service2,
                // Передаем мок браузера
                mockBrowser,
                // Передаем восстановленное хранилище сессии
                session2,
                // Передаем последовательность команд после перезапуска
                "list\nlimit " + shortUrl + " 10\nlist\nexit\n");

        // Проверяем, что при старте второй сессии автоматически загрузился сохраненный UUID
        assertTrue(out2.contains("Загружен сохраненный UUID пользователя: " + savedUuid));
        // Проверяем, что сохранилось количество совершенных переходов (2 из 5)
        assertTrue(out2.contains("Переходы: 2/5"), "Должно сохраниться количество совершенных переходов");
        // Проверяем, что восстановленный владелец смог изменить лимит своей ссылки
        assertTrue(out2.contains("Лимит переходов успешно обновлен до 10"));
        // Проверяем, что обновленный лимит (2 из 10) отображается в списке ссылок
        assertTrue(out2.contains("Переходы: 2/10"), "Новый лимит должен примениться от лица восстановленного владельца");
    }

    // Объявляем вспомогательный метод запуска консольной сессии с файловым хранилищем UUID
    private String runCli(
            // Передаем экземпляр сервиса
            LinkService service,
            // Передаем компонент открытия браузера
            DesktopBrowserOpener browser,
            // Передаем файловое хранилище сессии
            FileUserSessionStore sessionStore,
            // Передаем строку консольных команд
            String script) {
        // Оборачиваем строку команд во входной поток байтов UTF-8
        ByteArrayInputStream in = new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8));
        // Создаем буфер в памяти для сбора консольного вывода
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        // Создаем PrintStream поверх буфера в кодировке UTF-8
        PrintStream out = new PrintStream(outBuf, true, StandardCharsets.UTF_8);

        // Запускаем консольное приложение с подключенным хранилищем UUID сессии
        new ConsoleApp(service, browser, sessionStore, in, out).run();
        // Возвращаем весь консольный вывод в виде строки UTF-8
        return outBuf.toString(StandardCharsets.UTF_8);
    }
}
