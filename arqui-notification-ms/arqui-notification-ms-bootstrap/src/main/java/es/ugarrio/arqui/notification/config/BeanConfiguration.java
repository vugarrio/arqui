package es.ugarrio.arqui.notification.config;

import es.ugarrio.arqui.notification.output.EmailSender;
import es.ugarrio.arqui.notification.output.NotificationFinder;
import es.ugarrio.arqui.notification.output.NotificationSaver;
import es.ugarrio.arqui.notification.output.ProcessedEventRepository;
import es.ugarrio.arqui.notification.output.SmsSender;
import es.ugarrio.arqui.notification.output.UserDirectory;
import es.ugarrio.arqui.notification.output.WebNotification;
import es.ugarrio.arqui.notification.usecase.GetNotificationUseCase;
import es.ugarrio.arqui.notification.usecase.GetNotificationUseCaseImpl;
import es.ugarrio.arqui.notification.usecase.ListNotificationsUseCase;
import es.ugarrio.arqui.notification.usecase.ListNotificationsUseCaseImpl;
import es.ugarrio.arqui.notification.usecase.MarkNotificationAsReadUseCase;
import es.ugarrio.arqui.notification.usecase.MarkNotificationAsReadUseCaseImpl;
import es.ugarrio.arqui.notification.usecase.ProcessOrderPaidUseCase;
import es.ugarrio.arqui.notification.usecase.ProcessOrderPaidUseCaseImpl;
import es.ugarrio.arqui.notification.usecase.ProcessOrderStatusUseCase;
import es.ugarrio.arqui.notification.usecase.ProcessOrderStatusUseCaseImpl;
import es.ugarrio.arqui.notification.usecase.SendBulkNotificationUseCase;
import es.ugarrio.arqui.notification.usecase.SendBulkNotificationUseCaseImpl;
import es.ugarrio.arqui.notification.usecase.SendNotificationUseCase;
import es.ugarrio.arqui.notification.usecase.SendNotificationUseCaseImpl;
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
