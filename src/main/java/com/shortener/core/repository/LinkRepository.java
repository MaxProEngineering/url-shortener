package com.shortener.core.repository; // Объявление пакета интерфейсов репозитория

import java.time.Instant; // Импортируем класс Instant для передачи текущего времени при очистке устаревших ссылок
import java.util.List; // Импортируем интерфейс List для возврата списков ссылок
import java.util.Optional; // Импортируем контейнер Optional для безопасного возврата результата поиска
import java.util.UUID; // Импортируем класс UUID для поиска ссылок по идентификатору владельца
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки

// Объявляем интерфейс репозитория, определяющий контракт хранения и поиска коротких ссылок
public interface LinkRepository {
    // Объявляем метод сохранения новой или обновления существующей короткой ссылки
    void save(ShortLink link);
    // Объявляем метод поиска ссылки по её уникальному короткому коду
    Optional<ShortLink> findByCode(String code);
    // Объявляем метод получения всех ссылок, принадлежащих пользователю с заданным UUID
    List<ShortLink> findByOwner(UUID ownerId);
    // Объявляем метод удаления ссылки из хранилища по её короткому коду
    boolean deleteByCode(String code);
    // Объявляем метод массового удаления всех ссылок, срок жизни которых истек к моменту now
    List<ShortLink> removeExpired(Instant now);
}
