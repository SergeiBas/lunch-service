package com.lunch.order.model;

public enum OrderStatus {
    COLLECTING("Збір замовлень", "Триває збір замовлень", "Менеджер збирає вибір колег."),
    NEW("Нове", "Обід уже в планах!", "Замовлення отримано. Очікуємо підтвердження."),
    ACCEPTED("Прийнято", "Замовлення підтверджено", "Менеджер підтвердив замовлення."),
    PREPARING("Готується", "Ваш обід уже готується", "Кухня готує ваші страви."),
    ON_THE_WAY("В дорозі", "Кур'єр уже в дорозі", "Кур'єр їде до вас."),
    ARRIVED("Прибув", "Кур'єр прибув", "Кур'єр на місці, зустрічайте."),
    COMPLETED("Виконано", "Смачного!", "Замовлення доставлено."),
    REJECTED("Відхилено", "Замовлення відхилено", "На жаль, замовлення не вдалося виконати.");

    private final String label;
    private final String title;
    private final String description;

    OrderStatus(String label, String title, String description) {
        this.label = label;
        this.title = title;
        this.description = description;
    }

    public String getLabel() { return label; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }

    /** Номер кроку на шляху замовлення (1-6); для збору й відхилення 0. */
    public int getStep() {
        return switch (this) {
            case NEW -> 1;
            case ACCEPTED -> 2;
            case PREPARING -> 3;
            case ON_THE_WAY -> 4;
            case ARRIVED -> 5;
            case COMPLETED -> 6;
            default -> 0;
        };
    }

    /** Клас Bootstrap для кольору бейджа статусу. */
    public String getBadge() {
        return switch (this) {
            case NEW -> "text-bg-warning";
            case REJECTED -> "text-bg-danger";
            case COMPLETED -> "text-bg-success";
            default -> "text-bg-primary";
        };
    }
}