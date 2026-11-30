package com.shortener.core.service; // Объявление пакета сервисов ядра

import java.util.UUID; // Импортируем класс UUID для привязки генерации короткого кода к идентификатору пользователя

// Объявляем интерфейс генератора коротких кодов, определяющий контракт алгоритма сокращения
public interface ShortCodeGenerator {
    // Объявляем метод генерации короткого кода на основе исходного URL, UUID владельца и номера попытки
    String generate(String originalUrl, UUID ownerId, int attempt);
}
