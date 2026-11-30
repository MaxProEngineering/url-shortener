package com.shortener.core.exception; // Объявление пакета исключений ядра

// Объявляем пользовательское непроверяемое исключение для ошибок бизнес-логики сервиса
public class ShortenerException extends RuntimeException {
    // Объявляем конструктор исключения, принимающий понятное сообщение об ошибке для пользователя
    public ShortenerException(String message) {
        // Передаем сообщение об ошибке в родительский конструктор класса RuntimeException
        super(message);
    }
}
