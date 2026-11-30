package com.shortener; // Объявляем пакет модульных тестов приложения

import static org.junit.jupiter.api.Assertions.*; // Импортируем статические методы утверждений JUnit 5 (assertEquals, assertThrows и др.)
import static org.mockito.Mockito.*; // Импортируем статические методы библиотеки Mockito для создания заглушек и проверки вызовов
import java.time.Clock; // Импортируем абстрактный класс Clock для управления временем в тестах
import java.time.Duration; // Импортируем класс Duration для задания временных интервалов в тестах
import java.time.Instant; // Импортируем класс Instant для работы с фиксированными точками времени
import java.time.ZoneId; // Импортируем класс ZoneId для задания часового пояса
import java.time.ZoneOffset; // Импортируем константы смещения часового пояса UTC
import java.util.UUID; // Импортируем класс UUID для генерации тестовых идентификаторов пользователей
import org.junit.jupiter.api.BeforeEach; // Импортируем аннотацию @BeforeEach для инициализации окружения перед каждым тестом
import org.junit.jupiter.api.Test; // Импортируем аннотацию @Test для маркировки тестовых методов JUnit 5
import org.junit.jupiter.params.ParameterizedTest; // Импортируем аннотацию @ParameterizedTest для запуска теста с набором входных параметров
import org.junit.jupiter.params.provider.ValueSource; // Импортируем источник числовых значений @ValueSource для параметризованного теста TTL
import com.shortener.config.AppConfig; // Импортируем класс конфигурации приложения
import com.shortener.core.exception.ShortenerException; // Импортируем бизнес-исключение сервиса
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки
import com.shortener.core.service.LinkService; // Импортируем тестируемый сервис бизнес-логики
import com.shortener.core.service.NotificationListener; // Импортируем интерфейс слушателя событий уведомлений
import com.shortener.infra.Base62CodeGenerator; // Импортируем генератор коротких Base62-кодов
import com.shortener.infra.InMemoryLinkRepository; // Импортируем реализацию хранилища ссылок в оперативной памяти

// Объявляем класс модульных тестов для проверки всей бизнес-логики LinkService
class LinkServiceTest {

    // Объявляем поле для управляемых тестовых часов
    private MutableClock clock;
    // Объявляем поле для мок-объекта слушателя уведомлений
    private NotificationListener notifier;
    // Объявляем поле для тестируемого экземпляра сервиса
    private LinkService service;
    // Объявляем поле для тестовой конфигурации приложения
    private AppConfig config;

    // Объявляем метод подготовки свежего тестового окружения перед каждым тестом
    @BeforeEach
    void setUp() {
        // Инициализируем управляемые часы с фиксированной стартовой датой
        clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
        // Создаем мок-объект слушателя уведомлений через Mockito
        notifier = mock(NotificationListener.class);
        // Создаем тестовую конфигурацию (TTL 24 часа, интервал очистки 10 сек, дефолтный лимит 3, макс 100, длина 7)
        config = new AppConfig("clck.ru", Duration.ofHours(24), Duration.ofSeconds(10), 3, 100, 7);
        // Инициализируем новый экземпляр LinkService с чистым хранилищем в памяти
        service = new LinkService(
                // Передаем новое хранилище в памяти
                new InMemoryLinkRepository(),
                // Передаем генератор кодов заданной длины
                new Base62CodeGenerator(config.codeLength()),
                // Передаем тестовую конфигурацию
                config,
                // Передаем управляемые часы
                clock,
                // Передаем мок-слушатель уведомлений
                notifier);
    }

    // Объявляем тест проверки создания короткой ссылки с корректным URL
    @Test
    void shouldCreateShortLinkWithValidUrl() {
        // Генерируем случайный UUID пользователя
        UUID user = UUID.randomUUID();
        // Создаем короткую ссылку для адреса Baeldung с лимитом 5 переходов
        ShortLink link = service.createLink("https://baeldung.com", user, 5);

        // Проверяем, что короткий код не равен null
        assertNotNull(link.getCode());
        // Проверяем, что длина сгенерированного кода равна 7 символам
        assertEquals(7, link.getCode().length());
        // Проверяем, что исходный URL сохранился без искажений
        assertEquals("https://baeldung.com", link.getOriginalUrl());
        // Проверяем, что установленный лимит переходов равен 5
        assertEquals(5, link.getMaxClicks());
    }

    // Объявляем тест проверки уникальности коротких кодов для разных пользователей на один URL
    @Test
    void shouldGenerateUniqueCodesForDifferentUsersOnSameUrl() {
        // Задаем общий исходный URL
        String url = "https://stackoverflow.com";
        // Генерируем UUID первого пользователя
        UUID user1 = UUID.randomUUID();
        // Генерируем UUID второго пользователя
        UUID user2 = UUID.randomUUID();

        // Сокращаем ссылку от имени первого пользователя
        ShortLink link1 = service.createLink(url, user1, 5);
        // Сокращаем ту же ссылку от имени второго пользователя
        ShortLink link2 = service.createLink(url, user2, 5);

        // Проверяем, что разные пользователи получили разные короткие коды
        assertNotEquals(link1.getCode(), link2.getCode());
    }

    // Объявляем тест проверки возможности создания нескольких ссылок одним пользователем
    @Test
    void shouldAllowMultipleLinksForSameUser() {
        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Создаем первую короткую ссылку для пользователя
        service.createLink("https://example.com", user, 2);
        // Создаем вторую короткую ссылку для того же пользователя
        service.createLink("https://example.com", user, 3);

        // Проверяем, что в списке ссылок пользователя присутствуют обе ссылки
        assertEquals(2, service.getUserLinks(user).size());
    }
    // Объявляем тест проверки подсчета переходов, блокировки ссылки и отправки уведомлений при лимите
    @Test
    void shouldResolveAndTrackClicksUntilLimitReached() {
        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Создаем короткую ссылку с лимитом в 2 перехода
        ShortLink link = service.createLink("https://example.com", user, 2);
        // Формируем полный короткий URL для обращения к сервису
        String shortUrl = service.formatShortUrl(link.getCode());

        // Выполняем первый переход и проверяем возврат исходного URL
        assertEquals("https://example.com", service.resolveAndTrack(shortUrl));
        // Выполняем второй переход и проверяем возврат исходного URL
        assertEquals("https://example.com", service.resolveAndTrack(shortUrl));
        // Проверяем, что третий переход блокируется исключением ShortenerException
        assertThrows(ShortenerException.class, () -> service.resolveAndTrack(shortUrl));

         // Проверяем, что уведомление о последнем переходе сработало ровно 1 раз на 2-м клике
         verify(notifier, times(1)).onLastClickUsed(link);
         // Проверяем, что уведомление об исчерпании лимита сработало ровно 1 раз при попытке 3-го клика
         verify(notifier, times(1)).onLinkLimitReached(link);
    }

    // Объявляем тест проверки применения лимита переходов по умолчанию из конфигурации
    @Test
    void shouldUseDefaultLimitWhenCustomLimitNotProvided() {
        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Создаем ссылку без указания пользовательского лимита (передаем null)
        ShortLink link = service.createLink("https://example.com", user, null);

        // Проверяем, что применилось значение по умолчанию из конфигурации (3 перехода)
        assertEquals(3, link.getMaxClicks());
    }

    // Объявляем тест проверки валидации и отклонения некорректных URL
    @Test
    void shouldRejectInvalidUrl() {
        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Проверяем, что неподдерживаемый протокол FTP отклоняется
        assertThrows(ShortenerException.class, () -> service.createLink("ftp://example.com", user, 5));
        // Проверяем, что произвольный текст вместо URL отклоняется
        assertThrows(ShortenerException.class, () -> service.createLink("not-a-url", user, 5));
        // Проверяем, что пустая строка отклоняется
        assertThrows(ShortenerException.class, () -> service.createLink("", user, 5));
    }

    // Объявляем тест проверки валидации недопустимых значений лимита переходов
    @Test
    void shouldRejectInvalidClickLimit() {
        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Проверяем, что нулевой лимит отклоняется
        assertThrows(ShortenerException.class, () -> service.createLink("https://example.com", user, 0));
        // Проверяем, что лимит выше максимума из конфигурации (100) отклоняется
        assertThrows(ShortenerException.class, () -> service.createLink("https://example.com", user, 101));
    }

    // Объявляем тест проверки автоматического удаления ссылки по истечении TTL при обращении
    @Test
    void shouldExpireAndDeleteLinkAfterTtlOnAccess() {
        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Создаем ссылку со сроком жизни 24 часа
        ShortLink link = service.createLink("https://example.com", user, 10);

        // Переводим тестовые часы вперед на 24 часа и 1 секунду
        clock.advance(Duration.ofHours(24).plusSeconds(1));

        // Проверяем, что попытка перехода по просроченной ссылке вызывает исключение
        assertThrows(ShortenerException.class, () -> service.resolveAndTrack(link.getCode()));
        // Проверяем, что пользователю отправлено уведомление об истечении срока действия
        verify(notifier, times(1)).onLinkExpired(link);
        // Проверяем, что просроченная ссылка удалена из хранилища
        assertTrue(service.getUserLinks(user).isEmpty());
    }

    // Объявляем тест проверки работы фонового очистителя просроченных ссылок
    @Test
    void shouldPurgeExpiredLinksInBackgroundTask() {
        // Генерируем UUID владельца
        UUID user = UUID.randomUUID();
        // Создаем первую ссылку в начальный момент времени
        ShortLink active = service.createLink("https://example.com", user, 10);
        // Переводим часы вперед на 23 часа
        clock.advance(Duration.ofHours(23));
        // Создаем вторую (свежую) ссылку
        ShortLink fresh = service.createLink("https://example.com", user, 10);

        // Переводим часы еще на 2 часа вперед (первой ссылке 25ч, второй — 2ч)
        clock.advance(Duration.ofHours(2));
        // Запускаем фоновую массовую очистку просроченных ссылок
        int removedCount = service.purgeExpiredLinks();

        // Проверяем, что удалена ровно одна просроченная ссылка
        assertEquals(1, removedCount);
        // Проверяем, что по удаленной ссылке отправлено уведомление об истечении TTL
        verify(notifier, times(1)).onLinkExpired(active);
        // Проверяем, что в хранилище осталась ровно одна активная ссылка
        assertEquals(1, service.getUserLinks(user).size());
        // Проверяем, что оставшаяся ссылка является именно второй (свежей)
        assertEquals(fresh.getCode(), service.getUserLinks(user).get(0).getCode());
    }

    // Объявляем параметризованный тест проверки разных интервалов TTL (1 час и 24 часа)
    @ParameterizedTest
    // Задаем набор тестовых значений TTL в часах: 1 час и 24 часа (сутки)
    @ValueSource(longs = {1, 24})
    void shouldDeleteExpiredLinksForDifferentTtlIntervals(long ttlHours) {
        // Создаем конфигурацию с проверяемым значением времени жизни
        AppConfig customConfig =
                // Передаем заданный TTL в часах
                new AppConfig("clck.ru", Duration.ofHours(ttlHours), Duration.ofSeconds(10), 5, 100, 7);
        // Создаем отдельный экземпляр сервиса с этой конфигурацией
        LinkService customService = new LinkService(
                // Передаем новое хранилище в памяти
                new InMemoryLinkRepository(),
                // Передаем генератор кодов
                new Base62CodeGenerator(customConfig.codeLength()),
                // Передаем кастомную конфигурацию
                customConfig,
                // Передаем управляемые часы
                clock,
                // Передаем мок-слушатель уведомлений
                notifier);

        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Создаем короткую ссылку
        ShortLink link = customService.createLink("https://stackoverflow.com", user, 5);

        // Сдвигаем время до момента за 1 секунду до истечения срока
        clock.advance(Duration.ofHours(ttlHours).minusSeconds(1));
        // Проверяем, что ссылка еще активна и доступна для перехода
        assertEquals("https://stackoverflow.com", customService.resolveAndTrack(link.getCode()));

        // Сдвигаем время еще на 2 секунды вперед (срок жизни истек)
        clock.advance(Duration.ofSeconds(2));
        // Проверяем, что просроченная ссылка блокируется и удаляется
        assertThrows(ShortenerException.class, () -> customService.resolveAndTrack(link.getCode()));
        // Проверяем отправку уведомления об истечении срока
        verify(notifier, times(1)).onLinkExpired(link);
        // Проверяем, что ссылка удалена из списка пользователя
        assertTrue(customService.getUserLinks(user).isEmpty());
    }
    // Объявляем тест проверки программной установки TTL строго из системной конфигурации
    @Test
    void shouldSetTtlProgrammaticallyFromSystemConfigOnCreation() {
        // Генерируем UUID пользователя
        UUID user = UUID.randomUUID();
        // Фиксируем точное время создания ссылки
        Instant creationTime = clock.instant();

        // Создаем новую короткую ссылку
        ShortLink link = service.createLink("https://example.com", user, 5);

        // Проверяем, что срок действия равен моменту создания плюс системный TTL из конфигурации
        assertEquals(creationTime.plus(config.defaultTtl()), link.getExpiresAt());
    }

    // Объявляем тест проверки получения подробной информации о ссылке
    @Test
    void shouldReturnDetailedLinkInfo() {
        // Генерируем UUID владельца
        UUID owner = UUID.randomUUID();
        // Создаем ссылку с лимитом 5 переходов
        ShortLink created = service.createLink("https://example.com", owner, 5);
        // Совершаем один переход по ссылке
        service.resolveAndTrack(created.getCode());

        // Запрашиваем подробную информацию о ссылке через метод getLinkInfo
        ShortLink info = service.getLinkInfo(created.getCode());
        // Проверяем, что счетчик переходов равен 1
        assertEquals(1, info.getClickCount());
        // Проверяем, что максимальный лимит равен 5
        assertEquals(5, info.getMaxClicks());
        // Проверяем, что UUID владельца совпадает с создателем
        assertEquals(owner, info.getOwnerId());
    }

    // Объявляем тест проверки успешного изменения лимита переходов владельцем ссылки
    @Test
    void shouldAllowOwnerToUpdateClickLimit() {
        // Генерируем UUID владельца
        UUID owner = UUID.randomUUID();
        // Создаем ссылку с начальным лимитом в 1 переход
        ShortLink link = service.createLink("https://example.com", owner, 1);

        // Совершаем единственный разрешенный переход
        service.resolveAndTrack(link.getCode());
        // Проверяем, что повторный переход заблокирован
        assertThrows(ShortenerException.class, () -> service.resolveAndTrack(link.getCode()));

        // Увеличиваем лимит переходов до 5 от имени владельца
        service.updateLimit(link.getCode(), owner, 5);
        // Проверяем, что переход по ссылке снова разрешен
        assertEquals("https://example.com", service.resolveAndTrack(link.getCode()));
    }

    // Объявляем тест проверки запрета на изменение лимита чужим пользователем
    @Test
    void shouldForbidNonOwnerFromUpdatingLimit() {
        // Генерируем UUID владельца ссылки
        UUID owner = UUID.randomUUID();
        // Генерируем UUID постороннего пользователя
        UUID stranger = UUID.randomUUID();
        // Создаем ссылку от имени владельца
        ShortLink link = service.createLink("https://example.com", owner, 5);

        // Проверяем, что попытка изменить лимит посторонним пользователем вызывает исключение
        assertThrows(ShortenerException.class, () -> service.updateLimit(link.getCode(), stranger, 10));
    }

    // Объявляем тест проверки успешного удаления ссылки её владельцем
    @Test
    void shouldAllowOwnerToDeleteLink() {
        // Генерируем UUID владельца
        UUID owner = UUID.randomUUID();
        // Создаем короткую ссылку
        ShortLink link = service.createLink("https://example.com", owner, 5);

        // Удаляем ссылку от имени владельца
        service.deleteLink(link.getCode(), owner);
        // Проверяем, что после удаления ссылка недоступна
        assertThrows(ShortenerException.class, () -> service.resolveAndTrack(link.getCode()));
    }

    // Объявляем тест проверки запрета на удаление ссылки чужим пользователем
    @Test
    void shouldForbidNonOwnerFromDeletingLink() {
        // Генерируем UUID владельца ссылки
        UUID owner = UUID.randomUUID();
        // Генерируем UUID постороннего пользователя
        UUID stranger = UUID.randomUUID();
        // Создаем ссылку от имени владельца
        ShortLink link = service.createLink("https://example.com", owner, 5);

        // Проверяем, что попытка удалить чужую ссылку блокируется исключением
        assertThrows(ShortenerException.class, () -> service.deleteLink(link.getCode(), stranger));
    }

    // Объявляем тест проверки загрузки параметров из файла конфигурации
    @Test
    void shouldLoadPropertiesFromConfigFile() {
        // Загружаем конфигурацию из файла application.properties
        AppConfig loaded = AppConfig.load("application.properties");
        // Проверяем корректность прочитанного домена
        assertEquals("clck.ru", loaded.domain());
        // Проверяем корректность прочитанного времени жизни (86400 секунд = 24 часа)
        assertEquals(Duration.ofSeconds(86400), loaded.defaultTtl());
    }

    // Объявляем тест проверки извлечения короткого кода из разных форматов ввода
    @Test
    void shouldExtractCodeFromFullUrlOrRawCode() {
        // Проверяем извлечение кода из короткой ссылки без протокола
        assertEquals("3DZHeG", service.extractCode("clck.ru/3DZHeG"));
        // Проверяем извлечение кода из полной ссылки с протоколом https
        assertEquals("3DZHeG", service.extractCode("https://clck.ru/3DZHeG"));
        // Проверяем возврат сырого кода без домена
        assertEquals("3DZHeG", service.extractCode("3DZHeG"));
    }

    // Объявляем внутренний класс управляемых часов для детерминированного тестирования времени
    private static class MutableClock extends Clock {
        // Объявляем поле для хранения текущего виртуального времени
        private Instant current;

        // Объявляем конструктор управляемых часов
        MutableClock(Instant initial) {
            // Устанавливаем начальную точку времени
            this.current = initial;
        }

        // Объявляем метод сдвига виртуального времени вперед на заданный интервал
        void advance(Duration duration) {
            // Прибавляем длительность к текущему времени часов
            this.current = this.current.plus(duration);
        }

        // Переопределяем метод получения часового пояса
        @Override
        public ZoneId getZone() {
            // Возвращаем часовой пояс UTC
            return ZoneOffset.UTC;
        }

        // Переопределяем метод смены часового пояса
        @Override
        public Clock withZone(ZoneId zone) {
            // Возвращаем текущий экземпляр часов без изменений
            return this;
        }

        // Переопределяем метод получения текущего момента времени
        @Override
        public Instant instant() {
            // Возвращаем текущее виртуальное время
            return current;
        }
    }
}
