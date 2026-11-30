package com.shortener.infra; // Объявляем пакет инфраструктурного слоя приложения

import java.nio.charset.StandardCharsets; // Импортируем стандартные кодировки символов для преобразования строки в байты UTF-8
import java.security.MessageDigest; // Импортируем класс MessageDigest для вычисления криптографического хэша SHA-256
import java.security.NoSuchAlgorithmException; // Импортируем исключение NoSuchAlgorithmException на случай отсутствия алгоритма хэширования
import java.util.UUID; // Импортируем класс UUID для добавления уникальной «соли» пользователя в генерацию кода
import com.shortener.core.service.ShortCodeGenerator; // Импортируем контракт генератора коротких кодов из сервисного слоя ядра

// Объявляем реализацию генератора коротких ссылок на базе хэша SHA-256 и алфавита Base62
public class Base62CodeGenerator implements ShortCodeGenerator {
    // Объявляем константу алфавита Base62 (10 цифр + 26 заглавных + 26 строчных латинских букв)
    private static final String ALPHABET =
            // Задаем 62 безопасных для URL символа без спецзнаков
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    // Объявляем поле для хранения требуемой длины генерируемого короткого кода
    private final int length;

    // Объявляем конструктор генератора, принимающий длину кода из конфигурации
    public Base62CodeGenerator(int length) {
        // Сохраняем длину короткого кода в поле класса
        this.length = length;
    }

    // Объявляем метод генерации уникального короткого кода для URL, пользователя и номера попытки
    @Override
    public String generate(String originalUrl, UUID ownerId, int attempt) {
        // Открываем блок try для инициализации алгоритма хэширования SHA-256
        try {
            // Получаем экземпляр криптографического хэш-генератора SHA-256
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // Формируем уникальную исходную строку из UUID владельца, URL, наносекунд и счетчика попыток
            String seed = ownerId.toString() + ":" + originalUrl + ":" + System.nanoTime() + ":" + attempt;
            // Вычисляем 32-байтовый хэш SHA-256 от сформированной строки в кодировке UTF-8
            byte[] hash = digest.digest(seed.getBytes(StandardCharsets.UTF_8));

            // Создаем буфер StringBuilder для сборки итогового короткого кода заданной длины
            StringBuilder sb = new StringBuilder(length);
            // Проходим в цикле по первым байтам хэша согласно требуемой длине кода
            for (int i = 0; i < length; i++) {
                // Преобразуем знаковый байт в беззнаковое число (0..255) и берем остаток от деления на 62
                int index = Byte.toUnsignedInt(hash[i]) % ALPHABET.length();
                // Добавляем соответствующий символ из алфавита Base62 в результирующую строку
                sb.append(ALPHABET.charAt(index));
            }
            // Возвращаем готовый сгенерированный короткий код
            return sb.toString();
        // Перехватываем исключение, если стандартный алгоритм SHA-256 недоступен в JVM
        } catch (NoSuchAlgorithmException e) {
            // Выбрасываем непроверяемое исключение состояния среды выполнения
            throw new IllegalStateException("SHA-256 недоступен", e);
        }
    }
}
