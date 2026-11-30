package com.shortener.config; // Объявление пакета конфигурации приложения

import java.io.IOException; // Импортируем исключение IOException для обработки ошибок чтения файла настроек
import java.io.InputStream; // Импортируем класс InputStream для чтения ресурса из classpath
import java.time.Duration; // Импортируем класс Duration для представления интервалов времени (TTL и период очистки)
import java.util.Properties; // Импортируем класс Properties для разбора пар ключ-значение из .properties файла

// Объявляем неизменяемую запись (record) для хранения всех параметров конфигурации сервиса
public record AppConfig(
        // Объявляем параметр базового домена для коротких ссылок (например, clck.ru)
        String domain,
        // Объявляем параметр времени жизни короткой ссылки по умолчанию (TTL)
        Duration defaultTtl,
        // Объявляем интервал запуска фоновой проверки и удаления просроченных ссылок
        Duration cleanupInterval,
        // Объявляем лимит переходов по умолчанию, если пользователь не указал свой
        int defaultClickLimit,
        // Объявляем максимально допустимый лимит переходов для валидации ввода
        int maxClickLimit,
        // Объявляем длину генерируемого короткого кода (в символах)
        int codeLength) {

    // Объявляем статический фабричный метод загрузки конфигурации из файла ресурсов
    public static AppConfig load(String resourceName) {
        // Создаем пустой объект Properties для загрузки настроек
        Properties props = new Properties();
        // Открываем входной поток для чтения файла из ресурсов с автоматическим закрытием (try-with-resources)
        try (InputStream is = AppConfig.class.getClassLoader().getResourceAsStream(resourceName)) {
            // Проверяем, что файл конфигурации найден в ресурсах
            if (is != null) {
                // Загружаем все пары ключ-значение из файла в объект Properties
                props.load(is);
            }
        // Перехватываем возможную ошибку ввода-вывода при чтении файла
        } catch (IOException e) {
            // Выбрасываем непроверяемое исключение с описанием причины сбоя загрузки
            throw new IllegalStateException("Ошибка загрузки конфигурации: " + resourceName, e);
        }

        // Создаем и возвращаем заполненный объект конфигурации с резервными значениями по умолчанию
        return new AppConfig(
                // Читаем домен коротких ссылок (по умолчанию clck.ru)
                props.getProperty("app.domain", "clck.ru"),
                // Читаем время жизни ссылки в секундах и преобразуем в Duration (по умолчанию 86400 сек = 24 часа)
                Duration.ofSeconds(Long.parseLong(props.getProperty("app.ttl.seconds", "86400"))),
                // Читаем интервал фоновой очистки в секундах (по умолчанию 10 секунд)
                Duration.ofSeconds(Long.parseLong(props.getProperty("app.cleanup.interval.seconds", "10"))),
                // Читаем лимит переходов по умолчанию (по умолчанию 10)
                Integer.parseInt(props.getProperty("app.default.click.limit", "10")),
                // Читаем максимально допустимый лимит переходов (по умолчанию 10000)
                Integer.parseInt(props.getProperty("app.max.click.limit", "10000")),
                // Читаем длину генерируемого короткого кода (по умолчанию 7 символов)
                Integer.parseInt(props.getProperty("app.code.length", "7")));
    }
}
