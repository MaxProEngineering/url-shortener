package com.shortener.core.service; // Объявляем пакет сервисного слоя ядра приложения

import java.net.URI; // Импортируем класс URI для проверки корректности формата веб-адреса
import java.net.URISyntaxException; // Импортируем исключение URISyntaxException для перехвата ошибок парсинга URL
import java.time.Clock; // Импортируем класс Clock для получения текущего времени (удобно для тестирования)
import java.time.Instant; // Импортируем класс Instant для фиксации точных временных меток
import java.util.List; // Импортируем интерфейс List для работы со списками ссылок пользователя
import java.util.UUID; // Импортируем класс UUID для идентификации пользователей
import com.shortener.config.AppConfig; // Импортируем конфигурацию приложения с параметрами TTL и лимитов
import com.shortener.core.exception.ShortenerException; // Импортируем пользовательское бизнес-исключение сервиса
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки
import com.shortener.core.repository.LinkRepository; // Импортируем интерфейс репозитория для сохранения и поиска ссылок

// Объявляем основной класс бизнес-логики сервиса сокращения ссылок
public class LinkService {
    // Объявляем ссылку на хранилище ссылок
    private final LinkRepository repository;
    // Объявляем генератор уникальных коротких кодов
    private final ShortCodeGenerator codeGenerator;
    // Объявляем объект конфигурации приложения
    private final AppConfig config;
    // Объявляем источник системного времени
    private final Clock clock;
    // Объявляем слушателя событий для отправки уведомлений пользователю
    private final NotificationListener notificationListener;

    // Объявляем конструктор сервиса с внедрением всех зависимостей (DI)
    public LinkService(
            // Передаем реализацию репозитория ссылок
            LinkRepository repository,
            // Передаем реализацию генератора кодов
            ShortCodeGenerator codeGenerator,
            // Передаем конфигурацию приложения
            AppConfig config,
            // Передаем источник времени
            Clock clock,
            // Передаем обработчик уведомлений
            NotificationListener notificationListener) {
        // Сохраняем переданный репозиторий в поле класса
        this.repository = repository;
        // Сохраняем генератор кодов в поле класса
        this.codeGenerator = codeGenerator;
        // Сохраняем конфигурацию в поле класса
        this.config = config;
        // Сохраняем источник времени в поле класса
        this.clock = clock;
        // Сохраняем слушателя уведомлений в поле класса
        this.notificationListener = notificationListener;
    }

    // Объявляем метод создания новой короткой ссылки для пользователя
    public ShortLink createLink(String rawUrl, UUID ownerId, Integer customLimit) {
        // Проверяем переданный длинный URL на валидность
        validateUrl(rawUrl);
        // Проверяем, что идентификатор пользователя не равен null
        if (ownerId == null) {
            // Выбрасываем исключение, если UUID пользователя не передан
            throw new ShortenerException("UUID пользователя не может быть пустым.");
        }

        // Определяем итоговый лимит: пользовательский или из конфигурации по умолчанию
        int limit = (customLimit != null) ? customLimit : config.defaultClickLimit();
        // Проверяем, что лимит входит в допустимые границы
        validateLimit(limit);

        // Генерируем уникальный короткий код для данного пользователя и URL
        String code = generateUniqueCode(rawUrl, ownerId);
        // Получаем текущую временную метку создания ссылки
        Instant now = Instant.now(clock);
        // Вычисляем время истечения жизни ссылки путем прибавления системного TTL
        Instant expiresAt = now.plus(config.defaultTtl());

        // Создаем новый экземпляр доменной модели короткой ссылки
        ShortLink link = new ShortLink(code, rawUrl, ownerId, now, expiresAt, limit);
        // Сохраняем созданную ссылку в репозитории
        repository.save(link);
        // Возвращаем созданный объект ссылки вызывающему коду
        return link;
    }

    // Объявляем метод разрешения короткой ссылки и учета совершенного перехода
    public String resolveAndTrack(String shortUrlOrCode) {
        // Извлекаем чистый короткий код из переданной ссылки или строки
        String code = extractCode(shortUrlOrCode);
        // Ищем ссылку в репозитории по извлеченному коду
        ShortLink link = repository
                // Вызываем поиск по коду в хранилище
                .findByCode(code)
                // Если ссылка не найдена, выбрасываем исключение с подсказкой для пользователя
                .orElseThrow(() -> new ShortenerException(
                        // Указываем текст сообщения об отсутствии ссылки
                        "Ссылка не найдена или уже удалена. Создайте новую короткую ссылку."));

        // Получаем текущую временную метку для проверки срока жизни
        Instant now = Instant.now(clock);
        // Проверяем, не истекло ли время жизни ссылки на текущий момент
        if (link.isExpired(now)) {
            // Удаляем просроченную ссылку из репозитория
            repository.deleteByCode(code);
            // Отправляем уведомление об истечении срока жизни ссылки
            notificationListener.onLinkExpired(link);
            // Выбрасываем исключение с уведомлением о недоступности просроченной ссылки
            throw new ShortenerException(
                    // Указываем текст сообщения об истечении срока жизни
                    "Время жизни ссылки истекло. Ссылка удалена — пожалуйста, создайте новую.");
        }

        // Пытаемся атомарно увеличить счетчик переходов с проверкой лимита и срока
        if (!link.tryConsumeClick(now)) {
            // Если лимит уже исчерпан ранее, отправляем уведомление о блокировке ссылки
            notificationListener.onLinkLimitReached(link);
            // Выбрасываем исключение, блокирующее переход по ссылке
            throw new ShortenerException(
                    // Указываем текст сообщения об исчерпании лимита переходов
                    "Лимит переходов по ссылке исчерпан. Ссылка заблокирована — создайте новую.");
        }

        // Сохраняем обновленное состояние ссылки (с новым счетчиком переходов) в репозитории
        repository.save(link);

        // Проверяем, достиг ли счетчик переходов максимума сразу после текущего последнего клика
        if (link.isLimitReached()) {
            // Отправляем предупреждение о том, что выполнен последний разрешенный переход по ссылке
            notificationListener.onLastClickUsed(link);
        }

        // Возвращаем исходный длинный URL для перенаправления пользователя
        return link.getOriginalUrl();
    }

    // Объявляем метод получения подробной информации о ссылке по её коду или URL
    public ShortLink getLinkInfo(String shortUrlOrCode) {
        // Извлекаем чистый короткий код из входной строки
        String code = extractCode(shortUrlOrCode);
        // Возвращаем найденный объект ссылки или выбрасываем исключение, если она не найдена
        return repository
                // Вызываем поиск по коду в хранилище
                .findByCode(code)
                // Если ссылка отсутствует, выбрасываем исключение
                .orElseThrow(() -> new ShortenerException("Ссылка не найдена или уже удалена."));
    }

    // Объявляем метод изменения максимального лимита переходов владельцем ссылки
    public void updateLimit(String shortUrlOrCode, UUID requesterId, int newLimit) {
        // Проверяем, что новое значение лимита находится в допустимых границах
        validateLimit(newLimit);
        // Получаем ссылку с обязательной проверкой прав владения
        ShortLink link = getOwnedLink(shortUrlOrCode, requesterId);
        // Обновляем максимальный лимит переходов в объекте ссылки
        link.updateMaxClicks(newLimit);
        // Сохраняем обновленную ссылку в репозитории
        repository.save(link);
    }

    // Объявляем метод удаления короткой ссылки её владельцем
    public void deleteLink(String shortUrlOrCode, UUID requesterId) {
        // Получаем ссылку с обязательной проверкой прав владения
        ShortLink link = getOwnedLink(shortUrlOrCode, requesterId);
        // Удаляем ссылку из репозитория по её уникальному коду
        repository.deleteByCode(link.getCode());
    }
    // Объявляем метод получения списка всех ссылок, принадлежащих конкретному пользователю
    public List<ShortLink> getUserLinks(UUID ownerId) {
        // Возвращаем список ссылок из репозитория по идентификатору владельца
        return repository.findByOwner(ownerId);
    }

    // Объявляем метод массовой очистки всех просроченных ссылок (вызывается планировщиком)
    public int purgeExpiredLinks() {
        // Удаляем из репозитория все ссылки, чей срок жизни истек к текущему моменту
        List<ShortLink> removed = repository.removeExpired(Instant.now(clock));
        // Отправляем уведомление об истечении срока действия для каждой удаленной ссылки
        removed.forEach(notificationListener::onLinkExpired);
        // Возвращаем количество удаленных просроченных ссылок
        return removed.size();
    }

    // Объявляем метод формирования полного короткого URL с доменом из конфигурации
    public String formatShortUrl(String code) {
        // Объединяем домен сервиса, слэш и сгенерированный короткий код
        return config.domain() + "/" + code;
    }

    // Объявляем вспомогательный метод получения текущего времени из системных часов сервиса
    public Instant now() {
        // Возвращаем текущую временную метку
        return Instant.now(clock);
    }

    // Объявляем приватный метод поиска ссылки с проверкой прав доступа (только для владельца)
    private ShortLink getOwnedLink(String shortUrlOrCode, UUID requesterId) {
        // Извлекаем короткий код из входной строки
        String code = extractCode(shortUrlOrCode);
        // Ищем ссылку в хранилище по коду
        ShortLink link = repository
                // Выполняем поиск в репозитории
                .findByCode(code)
                // Выбрасываем исключение, если ссылка не существует
                .orElseThrow(() -> new ShortenerException("Ссылка не найдена."));

        // Сравниваем UUID владельца ссылки с UUID пользователя, запросившего операцию
        if (!link.getOwnerId().equals(requesterId)) {
            // Блокируем доступ и выбрасываем исключение, если пользователь не является создателем
            throw new ShortenerException("Доступ запрещен: вы не являетесь владельцем этой ссылки.");
        }
        // Возвращаем проверенный объект ссылки владельца
        return link;
    }

    // Объявляем приватный метод генерации уникального кода без коллизий в хранилище
    private String generateUniqueCode(String url, UUID ownerId) {
        // Выполняем до 10 попыток генерации уникального короткого кода
        for (int attempt = 0; attempt < 10; attempt++) {
            // Генерируем очередной код-кандидат на основе URL, UUID пользователя и номера попытки
            String candidate = codeGenerator.generate(url, ownerId, attempt);
            // Проверяем, что сгенерированный код еще не занят в репозитории
            if (repository.findByCode(candidate).isEmpty()) {
                // Возвращаем свободный уникальный код
                return candidate;
            }
        }
        // Если за 10 попыток свободный код не найден, выбрасываем исключение
        throw new ShortenerException("Не удалось сгенерировать уникальный код. Повторите попытку.");
    }

    // Объявляем публичный метод валидации входного URL
    public void validateUrl(String rawUrl) {
        // Проверяем, что строка URL не равна null и не состоит из пробелов
        if (rawUrl == null || rawUrl.isBlank()) {
            // Выбрасываем исключение при пустом URL
            throw new ShortenerException("URL не может быть пустым.");
        }
        // Открываем блок try для безопасного разбора строки как URI
        try {
            // Парсим переданную строку в объект URI
            URI uri = new URI(rawUrl);
            // Извлекаем схему (протокол) из разобранного URI
            String scheme = uri.getScheme();
            // Проверяем, что протокол указан и является либо http, либо https
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                // Выбрасываем исключение для неподдерживаемых протоколов
                throw new ShortenerException("Поддерживаются только протоколы http и https.");
            }
            // Проверяем, что в адресе присутствует корректное имя хоста (домена)
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                // Выбрасываем исключение, если домен отсутствует
                throw new ShortenerException("Некорректный домен в URL.");
            }
        // Перехватываем синтаксическую ошибку разбора URI
        } catch (URISyntaxException e) {
            // Оборачиваем стандартное исключение в бизнес-исключение сервиса
            throw new ShortenerException("Некорректный формат URL: " + e.getMessage());
        }
    }

    // Объявляем приватный метод проверки допустимых границ лимита переходов
    private void validateLimit(int limit) {
        // Проверяем, что лимит не меньше 1 и не превышает максимум из конфигурации
        if (limit < 1 || limit > config.maxClickLimit()) {
            // Выбрасываем исключение с указанием допустимого диапазона
            throw new ShortenerException(
                    // Формируем понятное сообщение об ошибке с границами из конфигурации
                    "Лимит переходов должен быть от 1 до " + config.maxClickLimit() + ".");
        }
    }

    // Объявляем публичный метод извлечения короткого кода из полной короткой ссылки или сырого кода
    public String extractCode(String input) {
        // Проверяем, что входная строка не пуста
        if (input == null || input.isBlank()) {
            // Выбрасываем исключение, если строка не передана
            throw new ShortenerException("Короткая ссылка не указана.");
        }
        // Удаляем лишние пробелы по краям входной строки
        String trimmed = input.trim();
        // Находим позицию последнего символа слэша в строке
        int slashIdx = trimmed.lastIndexOf('/');
        // Если слэш найден, возвращаем подстроку после него, иначе возвращаем всю строку как код
        return (slashIdx >= 0) ? trimmed.substring(slashIdx + 1) : trimmed;
    }
}
