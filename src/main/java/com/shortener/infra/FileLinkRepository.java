package com.shortener.infra; // Объявление пакета инфраструктурных компонентов

import java.io.IOException; // Импортируем исключение IOException для обработки ошибок записи и чтения файлов
import java.nio.charset.StandardCharsets; // Импортируем стандартные кодировки символов для работы с UTF-8
import java.nio.file.Files; // Импортируем утилитный класс Files для работы с файловой системой
import java.nio.file.Path; // Импортируем интерфейс Path для представления пути к файлу базы данных ссылок
import java.time.Instant; // Импортируем класс Instant для разбора и сохранения временных меток
import java.util.ArrayList; // Импортируем реализацию динамического списка ArrayList
import java.util.Base64; // Импортируем класс Base64 для безопасного кодирования URL без конфликтов с разделителями
import java.util.List; // Импортируем интерфейс List для возврата коллекций ссылок
import java.util.Map; // Импортируем интерфейс Map для хранения ссылок в оперативной памяти
import java.util.Optional; // Импортируем контейнер Optional для безопасного возврата результата поиска
import java.util.UUID; // Импортируем класс UUID для идентификации владельцев ссылок
import java.util.concurrent.ConcurrentHashMap; // Импортируем потокобезопасную хэш-таблицу ConcurrentHashMap
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки
import com.shortener.core.repository.LinkRepository; // Импортируем контракт репозитория ссылок

// Объявляем класс файлового репозитория с кэшированием в памяти и сохранением на диск
public class FileLinkRepository implements LinkRepository {
    // Объявляем путь к файлу на диске, в котором хранятся все ссылки
    private final Path storageFile;
    // Объявляем потокобезопасную карту для быстрого доступа к ссылкам по их короткому коду
    private final Map<String, ShortLink> storage = new ConcurrentHashMap<>();

    // Объявляем конструктор репозитория, принимающий путь к файлу хранения
    public FileLinkRepository(Path storageFile) {
        // Сохраняем путь к файлу в поле класса
        this.storageFile = storageFile;
        // Загружаем ранее сохраненные ссылки с диска при старте приложения
        loadFromFile();
    }

    // Объявляем синхронизированный метод сохранения или обновления ссылки
    @Override
    public synchronized void save(ShortLink link) {
        // Помещаем ссылку в оперативное хранилище по её уникальному коду
        storage.put(link.getCode(), link);
        // Немедленно записываем актуальное состояние хранилища на диск
        persistToFile();
    }

    // Объявляем метод поиска ссылки по короткому коду
    @Override
    public Optional<ShortLink> findByCode(String code) {
        // Возвращаем Optional с найденной ссылкой или пустой Optional, если код не найден
        return Optional.ofNullable(storage.get(code));
    }

    // Объявляем метод поиска всех ссылок, принадлежащих конкретному пользователю
    @Override
    public List<ShortLink> findByOwner(UUID ownerId) {
        // Получаем поток всех значений из карты хранилища
        return storage.values().stream()
                // Оставляем только те ссылки, у которых совпадает UUID владельца
                .filter(link -> link.getOwnerId().equals(ownerId))
                // Собираем отфильтрованные ссылки в неизменяемый список
                .toList();
    }

    // Объявляем синхронизированный метод удаления ссылки по её короткому коду
    @Override
    public synchronized boolean deleteByCode(String code) {
        // Удаляем запись из оперативного хранилища и проверяем, существовала ли она
        boolean removed = storage.remove(code) != null;
        // Если ссылка была действительно удалена, обновляем файл на диске
        if (removed) {
            // Перезаписываем файл хранилища без удаленной ссылки
            persistToFile();
        }
        // Возвращаем результат операции удаления
        return removed;
    }

    // Объявляем синхронизированный метод массового удаления просроченных ссылок
    @Override
    public synchronized List<ShortLink> removeExpired(Instant now) {
        // Создаем список для накопления удаленных просроченных ссылок
        List<ShortLink> expired = new ArrayList<>();
        // Проходим по всем записям в хранилище и удаляем те, чей срок действия истек
        storage.entrySet().removeIf(entry -> {
            // Проверяем, истек ли срок жизни текущей ссылки на момент now
            if (entry.getValue().isExpired(now)) {
                // Добавляем просроченную ссылку в список удаленных для последующего уведомления
                expired.add(entry.getValue());
                // Возвращаем true для удаления элемента из карты
                return true;
            }
            // Возвращаем false, оставляя активную ссылку в хранилище
            return false;
        });
        // Если была удалена хотя бы одна просроченная ссылка, обновляем файл на диске
        if (!expired.isEmpty()) {
            // Сохраняем актуальное состояние без просроченных ссылок
            persistToFile();
        }
        // Возвращаем список всех удаленных ссылок
        return expired;
    }
    // Объявляем синхронизированный метод принудительного сброса данных на диск при завершении работы
    public synchronized void flush() {
        // Записываем текущее состояние карты в файл
        persistToFile();
    }

    // Объявляем приватный метод загрузки ссылок из файла при инициализации репозитория
    private void loadFromFile() {
        // Проверяем, существует ли файл хранилища на диске
        if (!Files.exists(storageFile)) {
            // Если файла еще нет (первый запуск), выходим из метода без ошибки
            return;
        }
        // Открываем блок try для безопасного чтения и разбора строк файла
        try {
            // Считываем все строки из файла в кодировке UTF-8
            List<String> lines = Files.readAllLines(storageFile, StandardCharsets.UTF_8);
            // Проходим по каждой строке файла
            for (String line : lines) {
                // Пропускаем пустые строки
                if (line.isBlank()) continue;
                // Разбиваем строку на 7 полей по символу вертикальной черты
                String[] parts = line.split("\\|");
                // Проверяем, что строка содержит ровно 7 ожидаемых полей
                if (parts.length != 7) continue;

                // Извлекаем короткий код из первого поля
                String code = parts[0];
                // Декодируем исходный длинный URL из формата Base64 второго поля
                String originalUrl = new String(Base64.getDecoder().decode(parts[1]), StandardCharsets.UTF_8);
                // Восстанавливаем UUID владельца ссылки из третьего поля
                UUID ownerId = UUID.fromString(parts[2]);
                // Восстанавливаем временную метку создания ссылки из четвертого поля
                Instant createdAt = Instant.parse(parts[3]);
                // Восстанавливаем временную метку истечения срока жизни из пятого поля
                Instant expiresAt = Instant.parse(parts[4]);
                // Восстанавливаем максимальный лимит переходов из шестого поля
                int maxClicks = Integer.parseInt(parts[5]);
                // Восстанавливаем количество уже совершенных переходов из седьмого поля
                int clickCount = Integer.parseInt(parts[6]);

                // Создаем восстановленный экземпляр доменной модели ShortLink
                ShortLink link = new ShortLink(code, originalUrl, ownerId, createdAt, expiresAt, maxClicks);
                // Восстанавливаем счетчик совершенных переходов, прокручивая клики на момент создания
                for (int i = 0; i < clickCount; i++) {
                    // Увеличиваем внутренний счетчик переходов на единицу
                    link.tryConsumeClick(createdAt);
                }
                // Помещаем восстановленную ссылку в оперативную карту хранилища
                storage.put(code, link);
            }
        // Перехватываем возможные ошибки чтения или повреждения формата файла
        } catch (Exception e) {
            // Выводим предупреждение в поток ошибок без аварийного завершения программы
            System.err.println("[Предупреждение] Не удалось загрузить историю ссылок: " + e.getMessage());
        }
    }

    // Объявляем приватный метод сериализации всех ссылок из памяти в файл на диске
    private void persistToFile() {
        // Открываем блок try для перехвата ошибок ввода-вывода файловой системы
        try {
            // Проверяем, существует ли родительская директория для файла хранилища
            if (storageFile.getParent() != null) {
                // Создаем родительскую директорию (и все недостающие подпапки), если её еще нет
                Files.createDirectories(storageFile.getParent());
            }
            // Создаем список строк для записи в файл
            List<String> lines = new ArrayList<>();
            // Проходим по всем ссылкам в оперативном хранилище
            for (ShortLink l : storage.values()) {
                // Кодируем исходный URL в Base64, чтобы спецсимволы не ломали структуру файла
                String encodedUrl = Base64.getEncoder()
                        // Преобразуем строку URL в байты UTF-8 и кодируем в Base64
                        .encodeToString(l.getOriginalUrl().getBytes(StandardCharsets.UTF_8));
                // Объединяем все 7 атрибутов ссылки в одну строку через разделитель '|'
                lines.add(String.join(
                        // Задаем разделитель полей
                        "|",
                        // Добавляем короткий код
                        l.getCode(),
                        // Добавляем закодированный исходный URL
                        encodedUrl,
                        // Добавляем строковое представление UUID владельца
                        l.getOwnerId().toString(),
                        // Добавляем время создания в формате ISO-8601
                        l.getCreatedAt().toString(),
                        // Добавляем время истечения срока действия в формате ISO-8601
                        l.getExpiresAt().toString(),
                        // Добавляем максимальный лимит переходов
                        String.valueOf(l.getMaxClicks()),
                        // Добавляем текущее количество переходов
                        String.valueOf(l.getClickCount())));
            }
            // Записываем все сформированные строки в файл на диске в кодировке UTF-8
            Files.write(storageFile, lines, StandardCharsets.UTF_8);
        // Перехватываем ошибку записи на диск
        } catch (IOException e) {
            // Выводим предупреждение в стандартный поток ошибок
            System.err.println("[Предупреждение] Не удалось сохранить ссылки на диск: " + e.getMessage());
        }
    }
}
