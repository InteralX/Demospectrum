package ru.miet.demospectrum.service;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class RegionBoundaryService {

    public static String getRegionGeoJson(String regionName) {
        try (InputStreamReader reader = new InputStreamReader(
                RegionBoundaryService.class.getResourceAsStream("/Russia_regions.json"),
                StandardCharsets.UTF_8)) {

            Gson gson = new Gson();
            JsonObject root = gson.fromJson(reader, JsonObject.class);
            JsonArray features = root.getAsJsonArray("features");

            // Очищаем название из базы: убираем "область", "край", "республика" и лишние пробелы
            String cleanDbName = regionName.toLowerCase()
                    .replace("область", "")
                    .replace("обл.", "")
                    .replace("край", "")
                    .replace("республика", "")
                    .replace(" ", "")
                    .trim();

            for (int i = 0; i < features.size(); i++) {
                JsonObject feature = features.get(i).getAsJsonObject();
                JsonObject properties = feature.getAsJsonObject("properties");

                if (properties.has("region")) {
                    String jsonRegionName = properties.get("region").getAsString();

                    // Очищаем название из JSON точно так же
                    String cleanJsonName = jsonRegionName.toLowerCase()
                            .replace("область", "")
                            .replace("обл.", "")
                            .replace("край", "")
                            .replace("республика", "")
                            .replace(" ", "")
                            .trim();

                    // Сравниваем очищенные названия (например, "архангельская" == "архангельская")
                    if (cleanJsonName.equals(cleanDbName)) {
                        return feature.get("geometry").toString();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
}