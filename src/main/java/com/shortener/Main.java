package com.shortener; // Объявляем корневой пакет приложения

import java.nio.file.Path; // Импортируем класс Path для формирования путей к файлам локального хранилища
import java.time.Clock; // Импортируем класс Clock для передачи системного времени в сервис
import java.util.concurrent.Executors; // Импортируем фабрику исполнителей Executors для создания фонового планировщика
import java.util.concurrent.ScheduledExecutorService; // Импортируем интерфейс ScheduledExecutorService для периодической очистки ссылок по расписанию
import java.util.concurrent.TimeUnit; // Импортируем единицы измерения времени TimeUnit
import com.shortener.config.AppConfig; // Импортируем класс загрузки конфигурации приложения
import com.shortener.core.model.ShortLink; // Импортируем доменную модель короткой ссылки
import com.shortener.core.service.LinkService; // Импортируем основной сервис бизнес-логики
import com.shortener.core.service.NotificationListener; // Импортируем интерфейс слушателя событий для уведомления пользователя
import com.shortener.infra.Base62CodeGenerator; // Импортируем генератор коротких Base62-кодов
import com.shortener.infra.DesktopBrowserOpener; // Импортируем компонент открытия ссылок в системном браузере
import com.shortener.infra.FileLinkRepository; // Импортируем файловый репозиторий для сохранения ссылок на диск
import com.shortener.infra.FileUserSessionStore; // Импортируем файловое хранилище UUID пользовательской сессии
import com.shortener.ui.ConsoleApp; // Импортируем класс консольного пользовательского интерфейса

// Объявляем главный класс запуска приложения (точка сборки зависимостей DI)
public class Main {
    // Объявляем стандартную точку входа в Java-программу
    public static void main(String[] args) {
        // Загружаем конфигурацию приложения из файла application.properties
        AppConfig config = AppConfig.load("application.properties");

        // Создаем обработчик уведомлений для вывода сообщений пользователю в консоль
        NotificationListener consoleNotifier = new NotificationListener() {
            // Переопределяем реакцию на выполнение последнего разрешенного перехода по ссылке
            @Override
            public void onLastClickUsed(ShortLink link) {
                // Выводим предупреждение о том, что выполняется последний доступный переход
                System.out.println("\n[УВЕДОМЛЕНИЕ] Для ссылки " + config.domain() + "/" + link.getCode()
                        // Добавляем пояснение о предстоящем исчерпании лимита после этого перехода
                        + " осуществляется последний переход. После данного перехода лимит (" + link.getMaxClicks()
                        // Добавляем рекомендацию по созданию новой ссылки
                        + ") будет исчерпан и потребуется создание новой ссылки.");
            }

            // Переопределяем реакцию на попытку перехода по ссылке с уже исчерпанным лимитом
            @Override
            public void onLinkLimitReached(ShortLink link) {
                // Выводим уведомление о блокировке ссылки и предложение создать новую
                System.out.println("\n[УВЕДОМЛЕНИЕ] Для ссылки " + config.domain() + "/" + link.getCode()
                        // Добавляем информацию о достигнутом максимальном лимите
                        + " исчерпан лимит переходов (" + link.getMaxClicks() + "). Создайте новую ссылку.");
            }

            // Переопределяем реакцию на истечение времени жизни (TTL) ссылки
            @Override
            public void onLinkExpired(ShortLink link) {
                // Выводим уведомление об автоматическом удалении просроченной ссылки
                System.out.println("\n[УВЕДОМЛЕНИЕ] Срок жизни ссылки " + config.domain() + "/" + link.getCode()
                        // Добавляем пояснение об удалении ссылки по истечении срока
                        + " истек, ссылка удалена.");
            }
        };

        // Формируем путь к скрытой директории данных приложения в домашней папке пользователя
        Path appDir = Path.of(System.getProperty("user.home"), ".url-shortener");
        // Инициализируем файловый репозиторий ссылок поверх файла links.db
        FileLinkRepository repository = new FileLinkRepository(appDir.resolve("links.db"));
        // Инициализируем файловое хранилище UUID сессии поверх файла user.uuid
        FileUserSessionStore sessionStore = new FileUserSessionStore(appDir.resolve("user.uuid"));

        // Создаем экземпляр сервиса бизнес-логики, внедряя все подготовленные зависимости
        LinkService linkService = new LinkService(
                // Передаем файловый репозиторий ссылок
                repository,
                // Передаем генератор коротких кодов с длиной из конфигурации
                new Base62CodeGenerator(config.codeLength()),
                // Передаем объект конфигурации приложения
                config,
                // Передаем системные часы в часовом поясе UTC
                Clock.systemUTC(),
                // Передаем консольный слушатель уведомлений
                consoleNotifier);

        // Создаем однопоточный фоновый планировщик для автоматического удаления просроченных ссылок
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            // Создаем новый поток с понятным именем для отладки
            Thread t = new Thread(r, "ttl-cleanup-worker");
            // Помечаем поток как демон-поток, чтобы он не препятствовал завершению программы
            t.setDaemon(true);
            // Возвращаем настроенный поток планировщику
            return t;
        });

        // Получаем интервал запуска фоновой проверки TTL в секундах из конфигурации
        long intervalSec = config.cleanupInterval().toSeconds();
        // Запускаем периодическую задачу очистки просроченных ссылок по расписанию
        scheduler.scheduleAtFixedRate(linkService::purgeExpiredLinks, intervalSec, intervalSec, TimeUnit.SECONDS);

        // Открываем блок try-finally для гарантированного освобождения ресурсов при выходе
        try {
            // Запускаем главный цикл консольного приложения
            new ConsoleApp(linkService, new DesktopBrowserOpener(), sessionStore).run();
        // Выполняем завершающие действия при любом выходе из программы
        } finally {
            // Останавливаем фоновый планировщик очистки TTL
            scheduler.shutdownNow();
            // Принудительно сбрасываем актуальное состояние репозитория на диск
            repository.flush();
        }
    }
}
