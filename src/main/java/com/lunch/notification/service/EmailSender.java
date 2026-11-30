package com.lunch.notification.service;

/** Відправка листів. У проєкті замість реального SMTP використовується заглушка із записом у журнал. */
public interface EmailSender {
    void send(String to, String subject, String body);
}