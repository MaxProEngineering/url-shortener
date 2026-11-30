package com.shortener.core.model; // Объявление пакета доменных моделей

import java.time.Instant; // Импортируем класс Instant для хранения точных временных меток создания и истечения срока
import java.util.UUID; // Импортируем класс UUID для привязки ссылки к уникальному идентификатору создателя

// Объявляем доменную модель короткой ссылки
public class ShortLink {
    // Объявляем неизменяемый уникальный короткий код ссылки (например, 3DZHeG)
    private final String code;
    // Объявляем неизменяемый исходный длинный URL
    private final String originalUrl;
    // Объявляем неизменяемый UUID владельца (создателя) этой ссылки
    private final UUID ownerId;
    // Объявляем неизменяемую дату и время создания ссылки
    private final Instant createdAt;
    // Объявляем неизменяемую дату и время автоматического истечения срока действия (TTL)
    private final Instant expiresAt;
    // Объявляем изменяемый максимальный лимит переходов по ссылке
    private int maxClicks;
    // Объявляем изменяемый счетчик фактически совершенных переходов
    private int clickCount;

    // Объявляем конструктор доменной модели короткой ссылки
    public ShortLink(
            // Передаем сгенерированный короткий код
            String code,
            // Передаем исходный длинный URL
            String originalUrl,
            // Передаем UUID владельца ссылки
            UUID ownerId,
            // Передаем временную метку создания
            Instant createdAt,
            // Передаем временную метку истечения срока действия
            Instant expiresAt,
            // Передаем максимальное количество разрешенных переходов
            int maxClicks) {
        // Сохраняем короткий код в поле объекта
        this.code = code;
        // Сохраняем исходный URL в поле объекта
        this.originalUrl = originalUrl;
        // Сохраняем UUID владельца в поле объекта
        this.ownerId = ownerId;
        // Сохраняем время создания в поле объекта
        this.createdAt = createdAt;
        // Сохраняем время истечения срока жизни в поле объекта
        this.expiresAt = expiresAt;
        // Устанавливаем начальный лимит переходов
        this.maxClicks = maxClicks;
        // Инициализируем счетчик совершенных переходов нулем
        this.clickCount = 0;
    }

    // Объявляем метод проверки истечения времени жизни ссылки относительно переданного момента времени
    public boolean isExpired(Instant now) {
        // Возвращаем true, если текущее время наступило или превысило время истечения expiresAt
        return !now.isBefore(expiresAt);
    }

    // Объявляем потокобезопасный метод проверки исчерпания лимита переходов
    public synchronized boolean isLimitReached() {
        // Возвращаем true, если количество совершенных кликов достигло или превысило лимит
        return clickCount >= maxClicks;
    }

    // Объявляем потокобезопасный метод попытки засчитать один переход по ссылке
    public synchronized boolean tryConsumeClick(Instant now) {
        // Проверяем, не просрочена ли ссылка и не исчерпан ли лимит переходов
        if (isExpired(now) || isLimitReached()) {
            // Возвращаем false, блокируя переход по недоступной ссылке
            return false;
        }
        // Увеличиваем счетчик совершенных переходов на единицу
        clickCount++;
        // Возвращаем true, разрешая перенаправление на исходный URL
        return true;
    }

    // Объявляем потокобезопасный метод изменения максимального лимита переходов владельцем
    public synchronized void updateMaxClicks(int newMaxClicks) {
        // Записываем новое значение максимального лимита переходов
        this.maxClicks = newMaxClicks;
    }

    // Объявляем геттер для получения короткого кода ссылки
    public String getCode() {
        // Возвращаем короткий код
        return code;
    }

    // Объявляем геттер для получения исходного длинного URL
    public String getOriginalUrl() {
        // Возвращаем исходный URL
        return originalUrl;
    }

    // Объявляем геттер для получения UUID владельца ссылки
    public UUID getOwnerId() {
        // Возвращаем идентификатор создателя ссылки
        return ownerId;
    }

    // Объявляем геттер для получения времени создания ссылки
    public Instant getCreatedAt() {
        // Возвращаем временную метку создания
        return createdAt;
    }

    // Объявляем геттер для получения времени истечения срока жизни ссылки
    public Instant getExpiresAt() {
        // Возвращаем временную метку окончания действия
        return expiresAt;
    }

    // Объявляем потокобезопасный геттер для получения текущего максимального лимита кликов
    public synchronized int getMaxClicks() {
        // Возвращаем установленный лимит переходов
        return maxClicks;
    }

    // Объявляем потокобезопасный геттер для получения текущего количества совершенных переходов
    public synchronized int getClickCount() {
        // Возвращаем счетчик кликов
        return clickCount;
    }
}
