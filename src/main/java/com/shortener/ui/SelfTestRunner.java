package com.shortener.ui; // Объявляем пакет пользовательского консольного интерфейса

import java.io.ByteArrayInputStream; // Импортируем входной поток в памяти для имитации пользовательского ввода в тестах CLI
import java.io.ByteArrayOutputStream; // Импортируем выходной поток в памяти для перехвата вывода консоли в тестах CLI
import java.io.PrintStream; // Импортируем класс PrintStream для форматированного вывода отчета тестирования
import java.nio.charset.StandardCharsets; // Импортируем стандартные кодировки символов для работы с UTF-8
import java.time.Clock; // Импортируем абстрактный класс Clock для управления временем в тестах TTL
import java.time.Duration; // Импортируем класс Duration для задания интервалов времени
import java.time.Instant; // Импортируем класс Instant для работы с точками на временной шкале
import java.time.ZoneId; // Импортируем идентификатор часового пояса
import java.time.ZoneOffset; // Импортируем константы смещения часовых поясов
import java.util.ArrayList; // Импортируем реализацию динамического списка ArrayList
import java.util.List; // Импортируем интерфейс списка List
import java.util.UUID; // Импортируем класс UUID для генерации тестовых идентификаторов пользователей
import java.util.concurrent.atomic.AtomicInteger; // Импортируем потокобезопасный счетчик AtomicInteger для подсчета уведомлений
import java.util.regex.Matcher; // Импортируем класс Matcher для поиска совпадений по регулярным выражениям
import java.util.regex.Pattern; // Импортируем класс Pattern для компиляции регулярных выражений
import com.shortener.config.AppConfig; // Импортируем класс конфигурации приложения
import com.shortener.core.exception.ShortenerException; // Импортируем бизнес-исключение сервиса сокращения ссылок
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки
import com.shortener.core.service.LinkService; // Импортируем основной сервис бизнес-логики
import com.shortener.core.service.NotificationListener; // Импортируем интерфейс слушателя событий уведомлений
import com.shortener.infra.Base62CodeGenerator; // Импортируем генератор коротких Base62-кодов
import com.shortener.infra.DesktopBrowserOpener; // Импортируем обертку для открытия ссылок в системном браузере
import com.shortener.infra.InMemoryLinkRepository; // Импортируем хранилище ссылок в оперативной памяти

// Объявляем класс запуска встроенных автотестов из консольного меню
public class SelfTestRunner {

    // Объявляем внутреннюю запись (record) для хранения описания теста и его исполняемого действия
    private record TestCase(String description, Runnable action) {}

    // Объявляем публичный метод запуска всех 23 тестовых сценариев с выводом отчета в поток
    public void runAll(PrintStream out) {
        // Выводим заголовок запуска встроенного набора тестов
        out.println("======== Запуск встроенных автотестов системы (23 сценария) ========");

        // Формируем неизменяемый список всех 23 тестовых сценариев системы
        List<TestCase> tests = List.of(
                // Регистрируем тест №1 на создание короткой ссылки с валидным адресом
                new TestCase("1. Создание короткой ссылки с валидным URL", this::testCreateShortLink),
                // Регистрируем тест №2 на уникальность ссылок для разных пользователей
                new TestCase("2. Уникальность коротких ссылок для разных пользователей на один URL", this::testUniqueCodesForDifferentUsers),
                // Регистрируем тест №3 на хранение нескольких ссылок одного пользователя
                new TestCase("3. Поддержка нескольких ссылок у одного пользователя", this::testMultipleLinksForSameUser),
                // Регистрируем тест №4 на подсчет кликов и блокировку после исчерпания лимита
                new TestCase("4. Подсчет переходов и блокировка при исчерпании лимита", this::testClickLimitAndBlocking),
                // Регистрируем тест №5 на подстановку лимита по умолчанию из конфигурации
                new TestCase("5. Применение лимита по умолчанию из конфигурации", this::testDefaultLimitFromConfig),
                // Регистрируем тест №6 на отклонение некорректных URL
                new TestCase("6. Валидация и отклонение некорректных URL", this::testInvalidUrlValidation),
                // Регистрируем тест №7 на проверку границ лимита переходов
                new TestCase("7. Валидация границ лимита переходов", this::testInvalidLimitValidation),
                // Регистрируем тест №8 на удаление протухшей ссылки при обращении к ней
                new TestCase("8. Автоудаление ссылки по истечении TTL при попытке перехода", this::testExpireOnAccess),
                // Регистрируем тест №9 на работу фонового очистителя просроченных ссылок
                new TestCase("9. Фоновая очистка просроченных ссылок (планировщик TTL)", this::testBackgroundPurge),
                // Регистрируем тест №10 на удаление ссылок при разных интервалах TTL (1ч и 24ч)
                new TestCase("10. Проверка различных интервалов TTL (1 час и 24 часа)", this::testDifferentTtlIntervals),
                // Регистрируем тест №11 на программную установку времени жизни ссылки
                new TestCase("11. Программная установка TTL без возможности изменения пользователем", this::testProgrammaticTtl),
                // Регистрируем тест №12 на редактирование лимита владельцем ссылки
                new TestCase("12. Изменение лимита переходов владельцем ссылки", this::testOwnerUpdateLimit),
                // Регистрируем тест №13 на запрет редактирования лимита чужим пользователем
                new TestCase("13. Запрет изменения лимита чужим пользователем", this::testStrangerCannotUpdateLimit),
                // Регистрируем тест №14 на удаление ссылки её владельцем
                new TestCase("14. Удаление ссылки её владельцем", this::testOwnerDeleteLink),
                // Регистрируем тест №15 на запрет удаления ссылки чужим пользователем
                new TestCase("15. Запрет удаления ссылки чужим пользователем", this::testStrangerCannotDeleteLink),
                // Регистрируем тест №16 на загрузку параметров из файла конфигурации
                new TestCase("16. Чтение настроек из файла application.properties", this::testLoadConfig),
                // Регистрируем тест №17 на автогенерацию и сохранение UUID в CLI-сессии
                new TestCase("17. Генерация UUID при первом запросе и сохранение в сессии CLI", this::testCliUuidGenerationAndReuse),
                // Регистрируем тест №18 на уникальность ссылок разных пользователей через CLI
                new TestCase("18. Проверка уникальности ссылок разных пользователей через CLI", this::testCliMultiUserUniqueness),
                // Регистрируем тест №19 на редирект в браузер при вводе короткой ссылки
                new TestCase("19. Редирект в браузер при вводе короткой ссылки в консоль", this::testCliBrowserRedirect),
                // Регистрируем тест №20 на получение подробной статистики и статуса ссылки
                new TestCase("20. Получение подробной статистики и статуса ссылки (info)", this::testLinkDetailedInfo),
                // Регистрируем тест №21 на сохранение и восстановление UUID и ссылок на диск при перезапуске
                new TestCase("21. Сохранение и восстановление UUID и ссылок на диск при перезапуске", this::testFilePersistence),
                // Регистрируем тест №22 на работу интерактивного пошагового мастера (пункты меню 1–6)
                new TestCase("22. Работа интерактивного пошагового мастера (пункты меню 1–6)", this::testInteractiveWizard),
                // Регистрируем тест №23 на повторный ввод URL, ссылок и чисел в мастерах при ошибках
                new TestCase("23. Повторный ввод URL, ссылок и чисел в мастерах при ошибках", this::testWizardRetryOnInvalidInput)
        );

        // Инициализируем счетчик успешно пройденных тестов нулем
        int passed = 0;
        // Проходим в цикле по каждому тестовому сценарию из списка
        for (TestCase test : tests) {
            // Открываем блок try для перехвата возможных ошибок выполнения теста
            try {
                // Запускаем логику текущего теста
                test.action().run();
                // Выводим сообщение об успешном прохождении теста
                out.printf("✅ [ПРОЙДЕН] %s%n", test.description());
                // Увеличиваем счетчик пройденных тестов на единицу
                passed++;
            // Перехватываем любое исключение или ошибку проверки assertCondition
            } catch (Throwable e) {
                // Выводим сообщение о провале теста с указанием причины
                out.printf("❌ [ОШИБКА ] %s -> %s%n", test.description(), e.getMessage());
            }
        }

        // Выводим итоговую статистику по результатам прогона всех тестов
        out.printf("======== Итог: успешно пройдено %d из %d тестов ========%n", passed, tests.size());
    }
    // Объявляем вспомогательный метод создания изолированного тестового окружения
    private TestContext createContext() {
        // Создаем управляемые часы с фиксированным начальным временем
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
        // Инициализируем потокобезопасный счетчик уведомлений об исчерпании лимита
        AtomicInteger limitNotifications = new AtomicInteger(0);
        // Инициализируем потокобезопасный счетчик уведомлений об истечении TTL
        AtomicInteger expireNotifications = new AtomicInteger(0);
        // Создаем тестовую конфигурацию приложения с TTL 24 часа и дефолтным лимитом 3
        AppConfig config = new AppConfig("clck.ru", Duration.ofHours(24), Duration.ofSeconds(10), 3, 100, 7);

        // Создаем тестового слушателя событий для подсчета отправленных уведомлений
        NotificationListener listener = new NotificationListener() {
            // Переопределяем метод обработки события последнего разрешенного перехода
            @Override
            public void onLastClickUsed(ShortLink link) {
                // Увеличиваем счетчик уведомлений о лимите на единицу
                limitNotifications.incrementAndGet();
            }

            // Переопределяем метод обработки события достижения лимита переходов
            @Override
            public void onLinkLimitReached(ShortLink link) {
                // Увеличиваем счетчик уведомлений о лимите на единицу
                limitNotifications.incrementAndGet();
            }

            // Переопределяем метод обработки события истечения времени жизни ссылки
            @Override
            public void onLinkExpired(ShortLink link) {
                // Увеличиваем счетчик уведомлений об истечении срока на единицу
                expireNotifications.incrementAndGet();
            }
        };

        // Собираем экземпляр сервиса сокращения ссылок с хранилищем в памяти
        LinkService service = new LinkService(
                // Передаем новое изолированное хранилище в оперативной памяти
                new InMemoryLinkRepository(),
                // Передаем генератор Base62-кодов заданной длины
                new Base62CodeGenerator(config.codeLength()),
                // Передаем тестовую конфигурацию
                config,
                // Передаем управляемые тестовые часы
                clock,
                // Передаем тестового слушателя уведомлений
                listener);

        // Возвращаем упакованный контекст со всеми компонентами для теста
        return new TestContext(service, clock, config, limitNotifications, expireNotifications);
    }

    // Объявляем тест №1: проверка создания короткой ссылки с валидным URL
    private void testCreateShortLink() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Создаем короткую ссылку с лимитом 5 переходов
        ShortLink link = ctx.service.createLink("https://baeldung.com", UUID.randomUUID(), 5);
        // Проверяем, что длина сгенерированного короткого кода равна 7 символам
        assertCondition(link.getCode().length() == 7, "Неверная длина кода");
    }

    // Объявляем тест №2: проверка уникальности кодов для разных пользователей на один URL
    private void testUniqueCodesForDifferentUsers() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Задаем общий исходный URL для двух разных пользователей
        String url = "https://stackoverflow.com";
        // Создаем короткую ссылку для первого пользователя
        ShortLink l1 = ctx.service.createLink(url, UUID.randomUUID(), 5);
        // Создаем короткую ссылку для второго пользователя
        ShortLink l2 = ctx.service.createLink(url, UUID.randomUUID(), 5);
        // Проверяем, что сгенерированные коды не совпадают
        assertCondition(!l1.getCode().equals(l2.getCode()), "Коды для разных пользователей совпали");
    }

    // Объявляем тест №3: проверка хранения нескольких ссылок у одного пользователя
    private void testMultipleLinksForSameUser() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем единый идентификатор пользователя
        UUID user = UUID.randomUUID();
        // Создаем первую ссылку для этого пользователя
        ctx.service.createLink("https://example.com", user, 2);
        // Создаем вторую ссылку для этого же пользователя
        ctx.service.createLink("https://example.com", user, 3);
        // Проверяем, что в списке пользователя находятся обе созданные ссылки
        assertCondition(ctx.service.getUserLinks(user).size() == 2, "Ожидалось 2 ссылки у пользователя");
    }

    // Объявляем тест №4: проверка подсчета переходов, блокировки и уведомления при лимите
    private void testClickLimitAndBlocking() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Создаем ссылку с лимитом в 2 перехода
        ShortLink link = ctx.service.createLink("https://example.com", UUID.randomUUID(), 2);
        // Выполняем первый разрешенный переход по ссылке
        ctx.service.resolveAndTrack(link.getCode());
        // Выполняем второй разрешенный переход по ссылке
        ctx.service.resolveAndTrack(link.getCode());
        // Проверяем, что третий переход блокируется исключением
        assertThrows(() -> ctx.service.resolveAndTrack(link.getCode()));
        // Проверяем, что пользователю было отправлено уведомление об исчерпании лимита
        assertCondition(ctx.limitNotifications.get() >= 1, "Не пришло уведомление об исчерпании лимита");
    }

    // Объявляем тест №5: проверка подстановки лимита переходов по умолчанию
    private void testDefaultLimitFromConfig() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Создаем ссылку, передавая null вместо пользовательского лимита
        ShortLink link = ctx.service.createLink("https://example.com", UUID.randomUUID(), null);
        // Проверяем, что применился лимит по умолчанию (3) из конфигурации
        assertCondition(link.getMaxClicks() == 3, "Не применился лимит по умолчанию");
    }

    // Объявляем тест №6: проверка отклонения некорректных URL при создании ссылки
    private void testInvalidUrlValidation() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем идентификатор пользователя
        UUID user = UUID.randomUUID();
        // Проверяем отклонение ссылки с неподдерживаемым протоколом FTP
        assertThrows(() -> ctx.service.createLink("ftp://example.com", user, 5));
        // Проверяем отклонение произвольной строки вместо корректного адреса
        assertThrows(() -> ctx.service.createLink("invalid-url", user, 5));
    }

    // Объявляем тест №7: проверка валидации недопустимых значений лимита переходов
    private void testInvalidLimitValidation() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем идентификатор пользователя
        UUID user = UUID.randomUUID();
        // Проверяем отклонение нулевого лимита переходов
        assertThrows(() -> ctx.service.createLink("https://example.com", user, 0));
        // Проверяем отклонение лимита, превышающего максимум из конфигурации (100)
        assertThrows(() -> ctx.service.createLink("https://example.com", user, 101));
    }

    // Объявляем тест №8: проверка автоматического удаления просроченной ссылки при обращении
    private void testExpireOnAccess() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем идентификатор владельца ссылки
        UUID user = UUID.randomUUID();
        // Создаем ссылку со сроком жизни 24 часа
        ShortLink link = ctx.service.createLink("https://example.com", user, 10);
        // Переводим тестовые часы вперед на 24 часа и 1 секунду
        ctx.clock.advance(Duration.ofHours(24).plusSeconds(1));
        // Проверяем, что переход по просроченной ссылке блокируется исключением
        assertThrows(() -> ctx.service.resolveAndTrack(link.getCode()));
        // Проверяем, что сработало уведомление об истечении срока действия
        assertCondition(ctx.expireNotifications.get() == 1, "Не пришло уведомление об истечении TTL");
        // Проверяем, что просроченная ссылка удалена из хранилища
        assertCondition(ctx.service.getUserLinks(user).isEmpty(), "Протухшая ссылка не удалена");
    }

    // Объявляем тест №9: проверка фоновой массовой очистки просроченных ссылок
    private void testBackgroundPurge() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем идентификатор владельца ссылок
        UUID user = UUID.randomUUID();
        // Создаем первую ссылку в начальный момент времени
        ctx.service.createLink("https://example.com", user, 10);
        // Переводим часы вперед на 23 часа
        ctx.clock.advance(Duration.ofHours(23));
        // Создаем вторую (свежую) ссылку
        ShortLink fresh = ctx.service.createLink("https://example.com", user, 10);
        // Переводим часы еще на 2 часа вперед (первой ссылке 25ч, второй — 2ч)
        ctx.clock.advance(Duration.ofHours(2));
        // Запускаем фоновую очистку просроченных ссылок
        int removed = ctx.service.purgeExpiredLinks();
        // Проверяем, что удалена ровно 1 ссылка, а 1 осталась активной
        assertCondition(removed == 1 && ctx.service.getUserLinks(user).size() == 1, "Ошибка фоновой очистки");
        // Проверяем, что в хранилище осталась именно свежая ссылка
        assertCondition(ctx.service.getUserLinks(user).get(0).getCode().equals(fresh.getCode()), "Удалена свежая ссылка");
    }
    // Объявляем тест №10: проверка удаления ссылок при разных интервалах TTL (1 час и 24 часа)
    private void testDifferentTtlIntervals() {
        // Запускаем цикл по двум контрольным интервалам времени жизни: 1 час и 24 часа
        for (long hours : List.of(1L, 24L)) {
            // Создаем управляемые часы с начальной отметкой времени
            MutableClock clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
            // Создаем конфигурацию с текущим проверяемым значением TTL в часах
            AppConfig cfg = new AppConfig("clck.ru", Duration.ofHours(hours), Duration.ofSeconds(10), 5, 100, 7);
            // Инициализируем сервис с данной конфигурацией
            LinkService srv = new LinkService(
                    // Передаем новое хранилище в памяти
                    new InMemoryLinkRepository(),
                    // Передаем генератор кодов длиной 7 символов
                    new Base62CodeGenerator(7),
                    // Передаем конфигурацию с заданным TTL
                    cfg,
                    // Передаем управляемые часы
                    clock,
                    // Передаем пустой обработчик уведомлений
                    new NotificationListener() {
                        // Игнорируем событие последнего разрешенного перехода в этом тесте
                        @Override public void onLastClickUsed(ShortLink link) {}
                        // Игнорируем событие достижения лимита в этом тесте
                        @Override public void onLinkLimitReached(ShortLink link) {}
                        // Игнорируем событие истечения срока в этом тесте
                        @Override public void onLinkExpired(ShortLink link) {}
                    });
            // Создаем короткую ссылку для случайного пользователя
            ShortLink link = srv.createLink("https://example.com", UUID.randomUUID(), 5);
            // Переводим часы вперед на величину TTL плюс 1 секунда
            clock.advance(Duration.ofHours(hours).plusSeconds(1));
            // Проверяем, что просроченная ссылка удалена и переход по ней вызывает исключение
            assertThrows(() -> srv.resolveAndTrack(link.getCode()));
        }
    }

    // Объявляем тест №11: проверка программной установки TTL из конфигурации
    private void testProgrammaticTtl() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Фиксируем точное время создания ссылки
        Instant start = ctx.clock.instant();
        // Создаем новую короткую ссылку
        ShortLink link = ctx.service.createLink("https://example.com", UUID.randomUUID(), 5);
        // Проверяем, что срок истечения строго равен времени создания плюс системный TTL
        assertCondition(link.getExpiresAt().equals(start.plus(ctx.config.defaultTtl())), "TTL не совпадает с системным");
    }

    // Объявляем тест №12: проверка успешного изменения лимита владельцем ссылки
    private void testOwnerUpdateLimit() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем идентификатор владельца ссылки
        UUID owner = UUID.randomUUID();
        // Создаем ссылку с начальным лимитом в 1 переход
        ShortLink link = ctx.service.createLink("https://example.com", owner, 1);
        // Совершаем единственный разрешенный переход, исчерпывая лимит
        ctx.service.resolveAndTrack(link.getCode());
        // Увеличиваем лимит переходов до 5 от имени владельца
        ctx.service.updateLimit(link.getCode(), owner, 5);
        // Проверяем, что ссылка снова разблокирована и возвращает исходный URL
        assertCondition("https://example.com".equals(ctx.service.resolveAndTrack(link.getCode())), "Лимит не обновился");
    }

    // Объявляем тест №13: проверка запрета на изменение лимита чужим пользователем
    private void testStrangerCannotUpdateLimit() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Создаем ссылку от имени владельца
        ShortLink link = ctx.service.createLink("https://example.com", UUID.randomUUID(), 5);
        // Проверяем, что попытка изменить лимит от имени другого UUID вызывает исключение
        assertThrows(() -> ctx.service.updateLimit(link.getCode(), UUID.randomUUID(), 10));
    }

    // Объявляем тест №14: проверка успешного удаления ссылки её владельцем
    private void testOwnerDeleteLink() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем идентификатор владельца ссылки
        UUID owner = UUID.randomUUID();
        // Создаем короткую ссылку
        ShortLink link = ctx.service.createLink("https://example.com", owner, 5);
        // Удаляем ссылку от имени её владельца
        ctx.service.deleteLink(link.getCode(), owner);
        // Проверяем, что после удаления ссылка больше не доступна
        assertThrows(() -> ctx.service.resolveAndTrack(link.getCode()));
    }

    // Объявляем тест №15: проверка запрета на удаление ссылки чужим пользователем
    private void testStrangerCannotDeleteLink() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Создаем ссылку от имени владельца
        ShortLink link = ctx.service.createLink("https://example.com", UUID.randomUUID(), 5);
        // Проверяем, что попытка удалить ссылку от имени постороннего UUID блокируется
        assertThrows(() -> ctx.service.deleteLink(link.getCode(), UUID.randomUUID()));
    }

    // Объявляем тест №16: проверка загрузки параметров из файла application.properties
    private void testLoadConfig() {
        // Загружаем конфигурацию из файла ресурсов
        AppConfig loaded = AppConfig.load("application.properties");
        // Проверяем, что домен прочитан корректно и совпадает со значением clck.ru
        assertCondition("clck.ru".equals(loaded.domain()), "Неверный домен в конфиге");
    }

    // Объявляем тест №17: проверка генерации и сохранения UUID в консольной сессии
    private void testCliUuidGenerationAndReuse() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Выполняем серию консольных команд: создание двух ссылок с обязательными лимитами, вывод списка и выход
        String output = runCli(ctx.service, "shorten https://example.com\n2\nshorten https://example.com\n3\nlist\nexit\n", new ArrayList<>());
        // Ищем в выводе консоли строку со сгенерированным UUID
        Matcher m = Pattern.compile("Сгенерирован ваш UUID: ([0-9a-fA-F-]{36})").matcher(output);
        // Проверяем, что UUID был успешно сгенерирован при первом запросе
        assertCondition(m.find(), "UUID не сгенерирован");
        // Проверяем, что команда list отобразила ссылки именно этого сохраненного UUID
        assertCondition(output.contains("Ваши ссылки (" + m.group(1) + "):"), "UUID не сохранился в сессии");
    }

    // Объявляем тест №18: проверка уникальности ссылок разных пользователей через CLI
    private void testCliMultiUserUniqueness() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Выполняем сокращение одного URL от двух разных пользователей через консоль с обязательным вводом лимита
        String output = runCli(ctx.service, "shorten https://stackoverflow.com\n5\nuser new\nshorten https://stackoverflow.com\n5\nexit\n", new ArrayList<>());
        // Компилируем шаблон поиска сгенерированных коротких ссылок в выводе консоли
        Matcher m = Pattern.compile("Короткая ссылка: (clck\\.ru/[A-Za-z0-9]+)").matcher(output);
        // Создаем список для сбора найденных коротких ссылок
        List<String> links = new ArrayList<>();
        // Извлекаем все найденные короткие ссылки в список
        while (m.find()) links.add(m.group(1));
        // Проверяем, что созданы две ссылки и они отличаются друг от друга
        assertCondition(links.size() == 2 && !links.get(0).equals(links.get(1)), "В CLI ссылки пользователей совпали");
    }

    // Объявляем тест №19: проверка редиректа в браузер при вводе короткой ссылки в консоль
    private void testCliBrowserRedirect() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Создаем список для фиксации URL, переданных в браузер
        List<String> openedUrls = new ArrayList<>();
        // Создаем короткую ссылку через консольную команду с последующим вводом лимита 5
        String out1 = runCli(ctx.service, "shorten https://stackoverflow.com\n5\nexit\n", openedUrls);
        // Извлекаем созданную короткую ссылку из вывода консоли
        Matcher m = Pattern.compile("Короткая ссылка: (clck\\.ru/[A-Za-z0-9]+)").matcher(out1);
        // Проверяем, что короткая ссылка успешно создана
        assertCondition(m.find(), "Ссылка не создана");
        // Вводим полученную короткую ссылку напрямую в консоль для редиректа
        runCli(ctx.service, "open " + m.group(1) + "\nexit\n", openedUrls);
        // Проверяем, что браузер получил команду открыть исходный адрес
        assertCondition(openedUrls.size() == 1 && "https://stackoverflow.com".equals(openedUrls.get(0)), "Редирект в браузер не вызван");
    }

    // Объявляем тест №20: проверка получения подробной статистики и статуса ссылки
    private void testLinkDetailedInfo() {
        // Инициализируем тестовое окружение
        TestContext ctx = createContext();
        // Генерируем идентификатор владельца ссылки
        UUID owner = UUID.randomUUID();
        // Создаем короткую ссылку с лимитом 5 переходов
        ShortLink created = ctx.service.createLink("https://example.com", owner, 5);
        // Выполняем один переход по ссылке
        ctx.service.resolveAndTrack(created.getCode());

        // Запрашиваем подробную информацию о ссылке через сервис
        ShortLink info = ctx.service.getLinkInfo(created.getCode());
        // Проверяем, что счетчики переходов и лимита отображаются корректно
        assertCondition(info.getClickCount() == 1 && info.getMaxClicks() == 5, "Неверные счетчики в статистике");
        // Проверяем, что UUID владельца в статистике совпадает с создателем
        assertCondition(owner.equals(info.getOwnerId()), "Неверный UUID владельца в статистике");
    }

    // Объявляем тест №21: проверка сохранения и восстановления UUID и ссылок на диск при перезапуске
    private void testFilePersistence() {
        // Открываем блок try для безопасной работы с временными файлами
        try {
            // Создаем временную директорию для тестовых файлов
            java.nio.file.Path tmpDir = java.nio.file.Files.createTempDirectory("shortener-selftest-");
            // Задаем путь к временному файлу базы ссылок
            java.nio.file.Path linksFile = tmpDir.resolve("links.db");
            // Задаем путь к временному файлу UUID сессии
            java.nio.file.Path uuidFile = tmpDir.resolve("user.uuid");

            // Создаем тестовую конфигурацию приложения
            AppConfig cfg = new AppConfig("clck.ru", Duration.ofHours(24), Duration.ofSeconds(10), 3, 100, 7);
            // Создаем пустой слушатель уведомлений для этого теста
            NotificationListener noop = new NotificationListener() {
                // Игнорируем событие последнего разрешенного перехода
                @Override public void onLastClickUsed(ShortLink link) {}
                // Игнорируем событие достижения лимита переходов
                @Override public void onLinkLimitReached(ShortLink link) {}
                // Игнорируем событие истечения срока действия ссылки
                @Override public void onLinkExpired(ShortLink link) {}
            };

            // Инициализируем файловый репозиторий первой сессии
            com.shortener.infra.FileLinkRepository repo1 = new com.shortener.infra.FileLinkRepository(linksFile);
            // Инициализируем файловое хранилище UUID первой сессии
            com.shortener.infra.FileUserSessionStore store1 = new com.shortener.infra.FileUserSessionStore(uuidFile);
            // Создаем сервис первой сессии
            LinkService srv1 = new LinkService(repo1, new Base62CodeGenerator(7), cfg, Clock.systemUTC(), noop);
            // Запускаем первую сессию консоли и создаем ссылку с обязательным лимитом 5
            runCliWithStore(srv1, store1, "shorten https://example.com\n5\nexit\n", new ArrayList<>());
            // Сбрасываем данные репозитория на диск
            repo1.flush();

            // Инициализируем файловый репозиторий второй сессии с тех же файлов
            com.shortener.infra.FileLinkRepository repo2 = new com.shortener.infra.FileLinkRepository(linksFile);
            // Инициализируем файловое хранилище UUID второй сессии
            com.shortener.infra.FileUserSessionStore store2 = new com.shortener.infra.FileUserSessionStore(uuidFile);
            // Создаем сервис второй сессии
            LinkService srv2 = new LinkService(repo2, new Base62CodeGenerator(7), cfg, Clock.systemUTC(), noop);
            // Запускаем вторую сессию консоли и запрашиваем список ссылок
            String out2 = runCliWithStore(srv2, store2, "list\nexit\n", new ArrayList<>());

            // Проверяем, что UUID пользователя восстановился с диска
            assertCondition(out2.contains("Загружен сохраненный UUID пользователя:"), "UUID не восстановился с диска");
            // Проверяем, что созданная ссылка восстановилась с диска
            assertCondition(out2.contains("https://example.com"), "Ссылка не восстановилась с диска");

            // Удаляем временный файл ссылок
            java.nio.file.Files.deleteIfExists(linksFile);
            // Удаляем временный файл UUID
            java.nio.file.Files.deleteIfExists(uuidFile);
            // Удаляем временную директорию
            java.nio.file.Files.deleteIfExists(tmpDir);
        // Перехватываем любые ошибки ввода-вывода
        } catch (Exception e) {
            // Завершаем тест с ошибкой при сбое файловых операций
            throw new AssertionError("Ошибка файлового теста: " + e.getMessage());
        }
    }

    // Объявляем тест №22: проверка работы интерактивного пошагового мастера (пункты меню 1–6)
    private void testInteractiveWizard() {
        // Инициализируем изолированное тестовое окружение
        TestContext ctx = createContext();
        // Запускаем мастер создания ссылки (пункт 1), передаем URL, обязательный лимит 3 и выходим (0)
        String out1 = runCli(ctx.service, "1\nhttps://stackoverflow.com\n3\n0\n", new ArrayList<>());
        // Ищем в выводе консоли сгенерированный UUID владельца
        Matcher u = Pattern.compile("Сгенерирован ваш UUID: ([0-9a-fA-F-]{36})").matcher(out1);
        // Ищем созданную короткую ссылку в выводе консоли
        Matcher m = Pattern.compile("Короткая ссылка: (clck\\.ru/[A-Za-z0-9]+)").matcher(out1);
        // Проверяем, что пошаговый мастер успешно сгенерировал UUID и создал короткую ссылку
        assertCondition(u.find() && m.find(), "Мастер (пункт 1) не создал ссылку");
        // Входим под тем же UUID (пункт 7), удаляем ссылку (пункт 6 -> 'да'), проверяем список (4) и выходим (0)
        String out2 = runCli(ctx.service, "7\n" + u.group(1) + "\n6\n" + m.group(1) + "\nда\n4\n0\n", new ArrayList<>());
        // Проверяем, что ссылка была успешно удалена через пошаговый мастер
        assertCondition(out2.contains("Ссылка успешно удалена."), "Мастер (пункт 6) не удалил ссылку");
    }

    // Объявляем тест №23: проверка повторного ввода URL, ссылок и чисел в мастерах при ошибках
    private void testWizardRetryOnInvalidInput() {
        // Инициализируем изолированное тестовое окружение
        TestContext ctx = createContext();
        // Запускаем мастер создания ссылки (пункт 1): неверный URL -> верный URL -> abc -> 0 -> 7
        String out1 = runCli(ctx.service, "1\nbad-url\nhttps://stackoverflow.com\nabc\n0\n7\n0\n", new ArrayList<>());
        // Проверяем, что ссылка успешно создана после исправления ввода URL и лимита
        assertCondition(out1.contains("Лимит переходов: 7"), "Мастер (пункт 1) не удержал пользователя при ошибках ввода");

        // Извлекаем созданный UUID владельца из вывода первой сессии
        Matcher u = Pattern.compile("Сгенерирован ваш UUID: ([0-9a-fA-F-]{36})").matcher(out1);
        // Извлекаем созданную короткую ссылку из вывода первой сессии
        Matcher m = Pattern.compile("Короткая ссылка: (clck\\.ru/[A-Za-z0-9]+)").matcher(out1);
        // Проверяем, что оба значения успешно найдены
        assertCondition(u.find() && m.find(), "Не удалось извлечь UUID или короткую ссылку");

        // Формируем сценарий: неверный UUID в пункте 7 -> new -> отказ чужому в пункте 5 -> 'C' (англ.) -> вход владельцем -> повтор лимита
        String script2 = String.join("\n",
                // Открываем пункт 7, вводим неверный UUID, затем 'new'
                "7", "invalid-uuid", "new",
                // Открываем пункт 5, вводим ссылку владельца (отказ) и выходим по английской букве 'C'
                "5", m.group(1), "C",
                // Входим под UUID владельца через пункт 7
                "7", u.group(1),
                // Открываем пункт 5, вводим свою ссылку, затем неверный лимит ('bad', '999') и верный '20'
                "5", m.group(1), "bad", "999", "20",
                // Завершаем работу
                "0"
        // Добавляем завершающий перенос строки
        ) + "\n";

        // Выполняем сценарий в консоли
        String out2 = runCli(ctx.service, script2, new ArrayList<>());
        // Проверяем сообщение об ошибке формата UUID в пункте 7
        assertCondition(out2.contains("Некорректный формат UUID."), "Мастер (пункт 7) не удержал при неверном UUID");
        // Проверяем отказ доступа для чужого пользователя в пункте 5
        assertCondition(out2.contains("Доступ запрещен"), "Чужой пользователь не был отсечен на шаге 1/2");
        // Проверяем успешное обновление лимита владельцем после повторного ввода
        assertCondition(out2.contains("Лимит переходов успешно обновлен до 20"), "Лимит не обновился после повторного ввода");
    }

    // Объявляем вспомогательный метод прогона консольного сценария с перехватом потоков ввода/вывода
    private String runCli(LinkService service, String script, List<String> openedUrls) {
        // Оборачиваем строку команд во входной поток байтов UTF-8
        ByteArrayInputStream in = new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8));
        // Создаем буфер в памяти для сбора всего вывода консоли
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        // Создаем заглушку браузера, которая записывает открываемые адреса в список вместо запуска окна
        DesktopBrowserOpener mockBrowser = new DesktopBrowserOpener() {
            // Переопределяем метод открытия URL
            @Override
            public void open(String url) {
                // Добавляем переданный URL в контрольный список
                openedUrls.add(url);
            }
        };
        // Запускаем консольное приложение на виртуальных потоках ввода и вывода
        new ConsoleApp(service, mockBrowser, in, new PrintStream(outBuf, true, StandardCharsets.UTF_8)).run();
        // Возвращаем весь перехваченный вывод консоли в виде строки UTF-8
        return outBuf.toString(StandardCharsets.UTF_8);
    }

    // Объявляем вспомогательный метод прогона консольного сценария с файловым хранилищем сессии
    private String runCliWithStore(
            // Передаем экземпляр сервиса
            LinkService service,
            // Передаем файловое хранилище сессии
            com.shortener.infra.FileUserSessionStore store,
            // Передаем строку консольных команд
            String script,
            // Передаем список для перехвата открываемых ссылок
            List<String> openedUrls) {
        // Оборачиваем строку команд во входной поток байтов UTF-8
        ByteArrayInputStream in = new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8));
        // Создаем буфер в памяти для сбора консольного вывода
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        // Создаем заглушку браузера
        DesktopBrowserOpener mockBrowser = new DesktopBrowserOpener() {
            // Переопределяем метод открытия URL
            @Override public void open(String url) { openedUrls.add(url); }
        };
        // Запускаем консольное приложение с подключенным хранилищем UUID сессии
        new ConsoleApp(service, mockBrowser, store, in, new PrintStream(outBuf, true, StandardCharsets.UTF_8)).run();
        // Возвращаем весь собранный консольный вывод в виде строки UTF-8
        return outBuf.toString(StandardCharsets.UTF_8);
    }

    // Объявляем вспомогательный метод проверки истинности условия в тесте
    private void assertCondition(boolean condition, String errorMessage) {
        // Проверяем, ложно ли проверяемое условие
        if (!condition) {
            // Выбрасываем ошибку утверждения с описанием проблемы
            throw new AssertionError(errorMessage);
        }
    }

    // Объявляем вспомогательный метод проверки того, что действие выбрасывает ShortenerException
    private void assertThrows(Runnable action) {
        // Открываем блок try для выполнения проверяемого действия
        try {
            // Запускаем действие
            action.run();
        // Перехватываем ожидаемое бизнес-исключение
        } catch (ShortenerException expected) {
            // Успешно завершаем проверку, так как исключение было выброшено
            return;
        }
        // Если исключение не возникло, проваливаем тест с ошибкой
        throw new AssertionError("Ожидалось исключение ShortenerException, но операция прошла успешно");
    }

    // Объявляем внутреннюю запись (record) для группировки объектов тестового окружения
    private record TestContext(
            // Ссылка на тестируемый сервис
            LinkService service,
            // Управляемые часы теста
            MutableClock clock,
            // Тестовая конфигурация
            AppConfig config,
            // Счетчик уведомлений об исчерпании лимита
            AtomicInteger limitNotifications,
            // Счетчик уведомлений об истечении времени жизни
            AtomicInteger expireNotifications) {}

    // Объявляем внутренний класс управляемых часов для детерминированного тестирования TTL
    private static class MutableClock extends Clock {
        // Храним текущее виртуальное время часов
        private Instant current;

        // Конструктор управляемых часов с заданным начальным моментом времени
        MutableClock(Instant initial) {
            // Устанавливаем начальное время
            this.current = initial;
        }

        // Метод сдвига виртуального времени вперед на заданную длительность
        void advance(Duration duration) {
            // Прибавляем интервал к текущему времени
            this.current = this.current.plus(duration);
        }

        // Возвращаем часовой пояс UTC
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        // Возвращаем текущий экземпляр часов без смены часового пояса
        @Override public Clock withZone(ZoneId zone) { return this; }
        // Возвращаем текущую виртуальную временную метку
        @Override public Instant instant() { return current; }
    }
}
