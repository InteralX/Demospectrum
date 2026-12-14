package ru.miet.demospectrum.service;

import ru.miet.demospectrum.model.City;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class MigrationService {

    public static class MigrationFlow {
        public City from;
        public City to;
        public double volume; // Условный объём миграции

        public MigrationFlow(City from, City to, double volume) {
            this.from = from;
            this.to = to;
            this.volume = volume;
        }
    }

    /**
     * Создает список потоков миграции на основе изменения населения.
     * Города с сильной убылью (отрицательное изменение) становятся "источниками",
     * а города с сильным ростом - "приемниками".
     */
    public static List<MigrationFlow> generateFlows(List<City> cities) {
        List<MigrationFlow> flows = new ArrayList<>();
        if (cities == null || cities.size() < 2) return flows;

        // Сортируем города: сначала сильная убыль, потом сильный рост
        List<City> sortedByChange = new ArrayList<>(cities);
        sortedByChange.sort(Comparator.comparingDouble(City::getChangePercent));

        // Берем топ-5 "доноров" (где население упало сильнее всего)
        List<City> donors = new ArrayList<>();
        for (int i = 0; i < Math.min(5, sortedByChange.size()); i++) {
            if (sortedByChange.get(i).getChangePercent() < -5.0) { // Только если убыль больше 5%
                donors.add(sortedByChange.get(i));
            }
        }

        // Берем топ-5 "реципиентов" (где население выросло сильнее всего)
        List<City> recipients = new ArrayList<>();
        for (int i = sortedByChange.size() - 1; i >= Math.max(0, sortedByChange.size() - 5); i--) {
            if (sortedByChange.get(i).getChangePercent() > 5.0) { // Только если рост больше 5%
                recipients.add(sortedByChange.get(i));
            }
        }

        // Соединяем каждого донора с каждым реципиентом (для наглядности)
        for (City donor : donors) {
            for (City recipient : recipients) {
                // Объем миграции = среднее между убылью и ростом
                double volume = (Math.abs(donor.getChangePercent()) + recipient.getChangePercent()) / 2.0;
                if (volume > 10.0) { // Показываем только значимые потоки
                    flows.add(new MigrationFlow(donor, recipient, volume));
                }
            }
        }

        return flows;
    }
}