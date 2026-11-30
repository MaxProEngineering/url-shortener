package com.shortener.infra; // Объявление пакета инфраструктурных компонентов

import java.io.IOException; // Импортируем исключение IOException для обработки ошибок записи файла на диск
import java.nio.charset.StandardCharsets; // Импортируем стандартные кодировки символов для работы с UTF-8
import java.nio.file.Files; // Импортируем утилитный класс Files для чтения и записи файлов
import java.nio.file.Path; // Импортируем интерфейс Path для представления пути к файлу сессии
import java.util.Optional; // Импортируем контейнер Optional для безопасного возврата загруженного UUID
import java.util.UUID; // Импортируем класс UUID для идентификации пользователя

// Объявляем класс для сохранения и загрузки UUID текущей сессии пользователя на диске
public class FileUserSessionStore {
    // Объявляем неизменяемый путь к файлу, в котором хранится UUID пользователя
    private final Path sessionFile;

    // Объявляем конструктор хранилища сессии, принимающий путь к файлу
    public FileUserSessionStore(Path sessionFile) {
        // Сохраняем путь к файлу сессии в поле класса
        this.sessionFile = sessionFile;
    }

    // Объявляем метод загрузки сохраненного UUID пользователя из файла
    public Optional<UUID> loadUserId() {
        // Открываем блок try для безопасного чтения и парсинга файла сессии
        try {
            // Проверяем, существует ли файл сессии на диске
            if (!Files.exists(sessionFile)) {
                // Если файл отсутствует (первый запуск), возвращаем пустой Optional
                return Optional.empty();
            }
            // Считываем содержимое файла в кодировке UTF-8 и убираем лишние пробелы и переносы строк
            String content = Files.readString(sessionFile, StandardCharsets.UTF_8).trim();
            // Проверяем, не оказался ли файл пустым
            if (content.isEmpty()) {
                // Возвращаем пустой Optional, если идентификатор в файле не записан
                return Optional.empty();
            }
            // Преобразуем прочитанную строку в объект UUID и оборачиваем в Optional
            return Optional.of(UUID.fromString(content));
        // Перехватываем любые ошибки чтения файла или некорректного формата UUID
        } catch (Exception e) {
            // Возвращаем пустой Optional, чтобы программа продолжила работу как для нового пользователя
            return Optional.empty();
        }
    }

    // Объявляем метод сохранения активного UUID пользователя в файл на диске
    public void saveUserId(UUID userId) {
        // Открываем блок try для перехвата возможных ошибок файловой системы
        try {
            // Проверяем, указана ли родительская директория у файла сессии
            if (sessionFile.getParent() != null) {
                // Создаем родительскую директорию (и недостающие папки), если её еще нет
                Files.createDirectories(sessionFile.getParent());
            }
            // Записываем строковое представление UUID в файл в кодировке UTF-8
            Files.writeString(sessionFile, userId.toString(), StandardCharsets.UTF_8);
        // Перехватываем ошибку ввода-вывода при записи на диск
        } catch (IOException e) {
            // Выводим предупреждение в поток ошибок без аварийной остановки приложения
            System.err.println("[Предупреждение] Не удалось сохранить UUID в файл: " + e.getMessage());
        }
    }
}
