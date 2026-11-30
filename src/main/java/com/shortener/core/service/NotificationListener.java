package com.shortener.core.service; // Объявляем пакет сервисного слоя ядра приложения

import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки для передачи данных о событии

// Объявляем интерфейс слушателя событий для отправки уведомлений о статусе ссылок
public interface NotificationListener {
    // Объявляем метод уведомления пользователя о совершении последнего разрешённого перехода по ссылке
    void onLastClickUsed(ShortLink link);
    // Объявляем метод уведомления пользователя о попытке перехода при уже исчерпанном лимите
    void onLinkLimitReached(ShortLink link);
    // Объявляем метод уведомления пользователя об истечении времени жизни (TTL) и удалении ссылки
    void onLinkExpired(ShortLink link);
}
