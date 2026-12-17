package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpAlert;
import com.newsfeed.opinion.repository.OpAlertRepository;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class AlertNotificationService {
    private static final Logger log = LoggerFactory.getLogger(AlertNotificationService.class);
    private final OpAlertRepository alerts; private final Environment environment;
    public AlertNotificationService(OpAlertRepository alerts, Environment environment) { this.alerts = alerts; this.environment = environment; }
    @Scheduled(fixedDelay = 60000)
    public void notifyPending() {
        boolean enabled = environment.getProperty("opinion.alert.notify.enabled", Boolean.class, false);
        for (OpAlert alert : alerts.findPendingNotifications(PageRequest.of(0, 20))) {
            try {
                if (enabled) log.warn("[ALERT] level={} rule={} topic={} title={}", alert.level, alert.ruleCode, alert.topicId, alert.title);
                // TODO: 在此接入邮件或 webhook 等真实通知通道。
                alert.notifiedAt = LocalDateTime.now(); alert.notificationAttempts = (alert.notificationAttempts == null ? 0 : alert.notificationAttempts) + 1; alert.notificationError = null;
            } catch (Exception e) {
                alert.notificationAttempts = (alert.notificationAttempts == null ? 0 : alert.notificationAttempts) + 1;
                String message = e.getMessage() == null ? e.toString() : e.getMessage();
                alert.notificationError = message.substring(0, Math.min(500, message.length()));
            }
            alerts.save(alert);
        }
    }
}
