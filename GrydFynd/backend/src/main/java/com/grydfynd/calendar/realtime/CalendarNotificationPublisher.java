package com.grydfynd.calendar.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Publishes minimal calendar invalidation notifications to venue-scoped STOMP topics.
 * Publication errors are caught and logged without failing committed transactions.
 */
@Component
public class CalendarNotificationPublisher {

    private static final Logger log = LoggerFactory.getLogger(CalendarNotificationPublisher.class);

    private final SimpMessagingTemplate messagingTemplate;
    private final AtomicLong publishedCount = new AtomicLong();
    private final AtomicLong failureCount = new AtomicLong();

    public CalendarNotificationPublisher(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public static String topicForVenue(UUID tenantId, UUID venueId) {
        return "/topic/tenants/" + tenantId + "/venues/" + venueId + "/calendar";
    }

    public void publish(CalendarChangedEvent event) {
        String destination = topicForVenue(event.tenantId(), event.venueId());
        CalendarChangeNotification payload = CalendarChangeNotification.fromEvent(event);
        try {
            messagingTemplate.convertAndSend(destination, payload);
            publishedCount.incrementAndGet();
            log.debug("Published calendar notification [eventId={}, type={}, destination={}]",
                    event.eventId(), event.type(), destination);
        } catch (Exception ex) {
            failureCount.incrementAndGet();
            log.warn("Failed to publish calendar notification [eventId={}, type={}, destination={}]: {}",
                    event.eventId(), event.type(), destination, ex.getMessage());
        }
    }

    public long getPublishedCount() { return publishedCount.get(); }
    public long getFailureCount() { return failureCount.get(); }
}
