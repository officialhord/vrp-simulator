package com.example.vrp.service;

import com.example.vrp.domain.Location;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Objects;

public class GoogleMapsDistanceMatrixService {

    private static final Logger logger = LoggerFactory.getLogger(GoogleMapsDistanceMatrixService.class);
    private static final String BASE_URL = "https://maps.googleapis.com/maps/api/distancematrix/json?";
    private final String apiKey;
    private final OkHttpClient httpClient = new OkHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final Map<String, Long> travelTimeCache = new ConcurrentHashMap<>();

    public GoogleMapsDistanceMatrixService() {
        this.apiKey = loadApiKey();
        if (this.apiKey == null || this.apiKey.isEmpty()) {
            throw new IllegalStateException("Google Maps API Key not found. Please set 'google.maps.api.key' in application.properties.");
        }
    }

    private String loadApiKey() {
        Properties properties = new Properties();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (input == null) {
                logger.error("Sorry, unable to find application.properties");
                return null;
            }
            properties.load(input);
            return properties.getProperty("google.maps.api.key");
        } catch (IOException ex) {
            logger.error("Error loading application.properties", ex);
            return null;
        }
    }

    /**
     * Asynchronously retrieves travel time in seconds between an origin and destination.
     * Caches results to reduce API calls.
     *
     * @param origin      The origin location.
     * @param destination The destination location.
     * @return A CompletableFuture that will contain the travel time in seconds, or complete exceptionally.
     */
    public CompletableFuture<Long> getTravelTimeInSecondsAsync(Location origin, Location destination) {
        String cacheKey = origin.getId() + "-" + destination.getId(); // Using Location IDs for cache key
        if (travelTimeCache.containsKey(cacheKey)) {
            return CompletableFuture.completedFuture(travelTimeCache.get(cacheKey));
        }

        String url = BASE_URL + "origins=" + origin.getLatLngString()
                + "&destinations=" + destination.getLatLngString()
                + "&mode=driving"
                + "&departure_time=now" // Crucial for real-time traffic
                + "&key=" + apiKey;

        Request request = new Request.Builder().url(url).build();

        CompletableFuture<Long> future = new CompletableFuture<>();

        httpClient.newCall(request).enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                logger.error("Google Maps API call failed for {} to {}: {}", origin.getId(), destination.getId(), e.getMessage());
                future.completeExceptionally(e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try (response) { // try-with-resources for the response
                    if (!response.isSuccessful()) {
                        String errorBody = response.body() != null ? response.body().string() : "No error body";
                        IOException e = new IOException("Unexpected response code " + response.code() + ": " + errorBody);
                        logger.error("Google Maps API call for {} to {} failed: {}", origin.getId(), destination.getId(), e.getMessage());
                        future.completeExceptionally(e);
                        return;
                    }

                    String responseBody = Objects.requireNonNull(response.body()).string();
                    JsonNode root = objectMapper.readTree(responseBody);

                    JsonNode status = root.path("status");
                    if (!"OK".equals(status.asText())) {
                        String errorMessage = root.path("error_message").asText("Unknown error");
                        IOException e = new IOException("Google Maps API returned status " + status.asText() + ": " + errorMessage);
                        logger.error("Google Maps API returned error for {} to {}: {}", origin.getId(), destination.getId(), e.getMessage());
                        future.completeExceptionally(e);
                        return;
                    }

                    JsonNode element = root.path("rows").get(0).path("elements").get(0);
                    JsonNode elementStatus = element.path("status");

                    if ("OK".equals(elementStatus.asText())) {
                        JsonNode duration = element.path("duration");
                        if (duration.has("value")) {
                            long timeInSeconds = duration.path("value").asLong();
                            travelTimeCache.put(cacheKey, timeInSeconds);
                            future.complete(timeInSeconds);
                        } else {
                            IOException e = new IOException("Could not retrieve duration from Google Maps API response for " + origin.getId() + " to " + destination.getId());
                            logger.error("Google Maps API response parsing error: {}", e.getMessage());
                            future.completeExceptionally(e);
                        }
                    } else {
                        // Handle specific element-level errors (e.g., NOT_FOUND, ZERO_RESULTS)
                        IOException e = new IOException("Google Maps API element status for " + origin.getId() + " to " + destination.getId() + ": " + elementStatus.asText());
                        logger.warn("Google Maps API element status: {}", e.getMessage());
                        // Depending on your requirements, you might complete with a default value (e.g., 0) or throw
                        future.completeExceptionally(e);
                    }

                } catch (Exception e) {
                    logger.error("Error processing Google Maps API response for {} to {}: {}", origin.getId(), destination.getId(), e.getMessage());
                    future.completeExceptionally(e);
                }
            }
        });
        return future;
    }
}