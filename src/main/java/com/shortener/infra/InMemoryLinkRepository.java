package com.shortener.infra; // Объявление пакета инфраструктурных компонентов

import java.time.Instant; // Импортируем класс Instant для сравнения временных меток истечения срока жизни
import java.util.ArrayList; // Импортируем реализацию динамического списка ArrayList для сбора удаленных ссылок
import java.util.List; // Импортируем интерфейс List для возврата коллекций ссылок
import java.util.Map; // Импортируем интерфейс Map для хранения пар «короткий код — ссылка»
import java.util.Optional; // Импортируем контейнер Optional для безопасного возврата результата поиска
import java.util.UUID; // Импортируем класс UUID для фильтрации ссылок по владельцу
import java.util.concurrent.ConcurrentHashMap; // Импортируем потокобезопасную хэш-таблицу ConcurrentHashMap
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки
import com.shortener.core.repository.LinkRepository; // Импортируем контракт репозитория ссылок

// Объявляем потокобезопасную реализацию репозитория ссылок в оперативной памяти (используется в тестах)
public class InMemoryLinkRepository implements LinkRepository {
    // Объявляем потокобезопасную карту для хранения всех ссылок по их короткому коду
    private final Map<String, ShortLink> storage = new ConcurrentHashMap<>();

    // Объявляем метод сохранения или обновления короткой ссылки в памяти
    @Override
    public void save(ShortLink link) {
        // Помещаем ссылку в карту хранилища по ключу её уникального короткого кода
        storage.put(link.getCode(), link);
    }

    // Объявляем метод поиска ссылки по её короткому коду
    @Override
    public Optional<ShortLink> findByCode(String code) {
        // Возвращаем Optional с найденной ссылкой или пустой Optional, если код не найден
        return Optional.ofNullable(storage.get(code));
    }

    // Объявляем метод получения всех ссылок конкретного пользователя
    @Override
    public List<ShortLink> findByOwner(UUID ownerId) {
        // Открываем поток всех значений из карты хранилища
        return storage.values().stream()
                // Отбираем только те ссылки, у которых UUID владельца совпадает с переданным
                .filter(link -> link.getOwnerId().equals(ownerId))
                // Собираем результат фильтрации в неизменяемый список
                .toList();
    }

    // Объявляем метод удаления ссылки по её короткому коду
    @Override
    public boolean deleteByCode(String code) {
        // Удаляем запись из карты и возвращаем true, если ссылка существовала и была удалена
        return storage.remove(code) != null;
    }

    // Объявляем метод массового удаления просроченных ссылок на заданный момент времени
    @Override
    public List<ShortLink> removeExpired(Instant now) {
        // Создаем список для накопления удаляемых просроченных ссылок
        List<ShortLink> expired = new ArrayList<>();
        // Атомарно удаляем из карты все записи, у которых истек срок действия
        storage.entrySet().removeIf(entry -> {
            // Проверяем, истек ли срок жизни текущей ссылки на момент времени now
            if (entry.getValue().isExpired(now)) {
                // Добавляем просроченную ссылку в список удаленных для последующего уведомления
                expired.add(entry.getValue());
                // Возвращаем true для удаления элемента из карты
                return true;
            }
            // Возвращаем false, оставляя активную ссылку в хранилище
            return false;
        });
        // Возвращаем список всех удаленных просроченных ссылок
        return expired;
    }
}
