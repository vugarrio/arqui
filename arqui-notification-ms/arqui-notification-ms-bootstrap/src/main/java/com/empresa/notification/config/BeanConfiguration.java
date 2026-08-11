package com.empresa.notification.config;

import com.empresa.notification.output.EmailSender;
import com.empresa.notification.output.NotificationFinder;
import com.empresa.notification.output.NotificationSaver;
import com.empresa.notification.output.ProcessedEventRepository;
import com.empresa.notification.output.SmsSender;
import com.empresa.notification.output.UserDirectory;
import com.empresa.notification.output.WebNotification;
import com.empresa.notification.usecase.GetNotificationUseCase;
import com.empresa.notification.usecase.GetNotificationUseCaseImpl;
import com.empresa.notification.usecase.ListNotificationsUseCase;
import com.empresa.notification.usecase.ListNotificationsUseCaseImpl;
import com.empresa.notification.usecase.MarkNotificationAsReadUseCase;
import com.empresa.notification.usecase.MarkNotificationAsReadUseCaseImpl;
import com.empresa.notification.usecase.ProcessOrderPaidUseCase;
import com.empresa.notification.usecase.ProcessOrderPaidUseCaseImpl;
import com.empresa.notification.usecase.ProcessOrderStatusUseCase;
import com.empresa.notification.usecase.ProcessOrderStatusUseCaseImpl;
import com.empresa.notification.usecase.SendBulkNotificationUseCase;
import com.empresa.notification.usecase.SendBulkNotificationUseCaseImpl;
import com.empresa.notification.usecase.SendNotificationUseCase;
import com.empresa.notification.usecase.SendNotificationUseCaseImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Composition root: los XxxUseCaseImpl de application no llevan @Service — aquí se
 * declaran como beans (D-1, cierra la desviación con product-ms/order-ms/billing-ms).
 *
 * Sin frontera transaccional con el helper transactional(...) que usan esos otros
 * micros: aquí hay I/O externo real entre los saves — el proveedor de email/SMS
 * (SendNotificationUseCaseImpl) y la resolución de destinatario contra user-ms
 * (ProcessOrderPaidUseCaseImpl) — y envolver eso en una transacción de BD retendría
 * una conexión del pool mientras se espera a un tercero. Cada save() ya es atómico
 * por su cuenta vía Spring Data JDBC; el detalle completo está en
 * technical-debt.md § D-1.
 */
@Configuration
public class BeanConfiguration {

    @Bean
    public SendNotificationUseCase sendNotificationUseCase(NotificationSaver notificationSaver,
                                                            EmailSender emailSender,
                                                            SmsSender smsSender,
                                                            WebNotification webNotification) {
        return new SendNotificationUseCaseImpl(notificationSaver, emailSender, smsSender, webNotification);
    }

    @Bean
    public SendBulkNotificationUseCase sendBulkNotificationUseCase(SendNotificationUseCase sendNotificationUseCase) {
        return new SendBulkNotificationUseCaseImpl(sendNotificationUseCase);
    }

    @Bean
    public GetNotificationUseCase getNotificationUseCase(NotificationFinder notificationFinder) {
        return new GetNotificationUseCaseImpl(notificationFinder);
    }

    @Bean
    public ListNotificationsUseCase listNotificationsUseCase(NotificationFinder notificationFinder) {
        return new ListNotificationsUseCaseImpl(notificationFinder);
    }

    @Bean
    public MarkNotificationAsReadUseCase markNotificationAsReadUseCase(NotificationFinder notificationFinder,
                                                                       NotificationSaver notificationSaver) {
        return new MarkNotificationAsReadUseCaseImpl(notificationFinder, notificationSaver);
    }

    @Bean
    public ProcessOrderPaidUseCase processOrderPaidUseCase(ProcessedEventRepository processedEventRepository,
                                                            UserDirectory userDirectory,
                                                            SendNotificationUseCase sendNotificationUseCase) {
        return new ProcessOrderPaidUseCaseImpl(processedEventRepository, userDirectory, sendNotificationUseCase);
    }

    @Bean
    public ProcessOrderStatusUseCase processOrderStatusUseCase(ProcessedEventRepository processedEventRepository,
                                                                SendNotificationUseCase sendNotificationUseCase) {
        return new ProcessOrderStatusUseCaseImpl(processedEventRepository, sendNotificationUseCase);
    }
}
