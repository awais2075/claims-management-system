package com.claims.backend.observability;

import com.claims.backend.model.Market;
import com.claims.backend.model.enums.NotificationStatus;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.ClaimSpecifications;
import com.claims.backend.repository.ClaimSubStatusRepository;
import com.claims.backend.repository.MarketRepository;
import com.claims.backend.repository.NotificationRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The work waiting, as gauges: open claims per market and stage, claims nobody has picked up,
 * the age of the oldest open claim, and the email outbox. Counted from the database on a
 * schedule rather than on every scrape, so monitoring never adds load per request.
 */
@Component
public class BacklogMetrics {

    private final ClaimRepository claims;
    private final MarketRepository markets;
    private final ClaimSubStatusRepository subStatuses;
    private final NotificationRepository notifications;
    private final Clock clock;

    private final MultiGauge open;
    private final MultiGauge waiting;
    private final MultiGauge oldest;
    private final MultiGauge outbox;

    public BacklogMetrics(ClaimRepository claims, MarketRepository markets, ClaimSubStatusRepository subStatuses,
                          NotificationRepository notifications, Clock clock, MeterRegistry registry) {
        this.claims = claims;
        this.markets = markets;
        this.subStatuses = subStatuses;
        this.notifications = notifications;
        this.clock = clock;
        this.open = MultiGauge.builder("claims.open").description("Open claims, by market and stage").register(registry);
        this.waiting = MultiGauge.builder("claims.waiting")
            .description("Open claims nobody holds for their stage (the pick-up queue)").register(registry);
        this.oldest = MultiGauge.builder("claims.open.oldest.age").baseUnit("seconds")
            .description("Age of the oldest open claim, by market").register(registry);
        this.outbox = MultiGauge.builder("notifications.outbox").description("Emails in the outbox, by status").register(registry);
    }

    @Scheduled(initialDelayString = "${claims.metrics.backlog-initial-delay:5s}",
               fixedDelayString = "${claims.metrics.backlog-refresh:30s}")
    @Transactional(readOnly = true)
    public void refresh() {
        var marketCodes = markets.findAll().stream().filter(Market::isActive).map(Market::getCode).sorted().toList();
        var stages = subStatuses.findByTerminalFalse().stream().map(s -> s.getCode()).toList();

        var counts = new HashMap<String, Long>();
        var oldestByMarket = new HashMap<String, java.time.Instant>();
        for (var row : claims.countOpenByMarketAndStage()) {
            counts.put(row.getMarket() + "/" + row.getStage(), row.getTotal());
            oldestByMarket.merge(row.getMarket(), row.getOldest(), (a, b) -> a.isBefore(b) ? a : b);
        }

        // Every market and stage, zeros included, so a stage that empties shows 0 instead of vanishing.
        var openRows = new ArrayList<MultiGauge.Row<?>>();
        var waitingRows = new ArrayList<MultiGauge.Row<?>>();
        var oldestRows = new ArrayList<MultiGauge.Row<?>>();
        var now = clock.instant();
        for (var market : marketCodes) {
            for (var stage : stages) {
                openRows.add(MultiGauge.Row.of(Tags.of("market", market, "stage", stage), counts.getOrDefault(market + "/" + stage, 0L)));
            }
            waitingRows.add(MultiGauge.Row.of(Tags.of("market", market),
                claims.count(ClaimSpecifications.waitingForPickUp().and(ClaimSpecifications.equalTo("marketCode", market)))));
            var first = oldestByMarket.get(market);
            oldestRows.add(MultiGauge.Row.of(Tags.of("market", market), first == null ? 0 : Duration.between(first, now).toSeconds()));
        }
        open.register(openRows, true);
        waiting.register(waitingRows, true);
        oldest.register(oldestRows, true);

        List<MultiGauge.Row<?>> outboxRows = new ArrayList<>();
        for (var status : NotificationStatus.values()) {
            if (status != NotificationStatus.SENT) {
                outboxRows.add(MultiGauge.Row.of(Tags.of("status", status.name()), notifications.countByStatus(status)));
            }
        }
        outbox.register(outboxRows, true);
    }
}
