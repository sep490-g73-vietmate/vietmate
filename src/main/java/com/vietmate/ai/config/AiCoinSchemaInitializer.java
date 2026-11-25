package com.vietmate.ai.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

/**
 * Ensures the 4 AI Coin & Feedback tables exist in MySQL before Hibernate's {@code ddl-auto=validate} runs,
 * so existing development databases do not need to drop/recreate all tables when pulling this feature.
 */
@Component
public class AiCoinSchemaInitializer implements BeanPostProcessor {

    private static final Logger log = LoggerFactory.getLogger(AiCoinSchemaInitializer.class);

    private static final List<String> DDLS = List.of(
            """
            CREATE TABLE IF NOT EXISTS ai_wallets (
              id              BIGINT   NOT NULL AUTO_INCREMENT,
              user_id         BIGINT   NOT NULL,
              balance         INT      NOT NULL DEFAULT 0,
              lifetime_earned INT      NOT NULL DEFAULT 0,
              lifetime_spent  INT      NOT NULL DEFAULT 0,
              last_checkin_on DATE     NULL,
              created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
              updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
              PRIMARY KEY (id),
              UNIQUE KEY uk_ai_wallets_user (user_id),
              CONSTRAINT fk_ai_wallets_users   FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
              CONSTRAINT chk_ai_wallets_totals CHECK (balance >= 0 AND lifetime_earned >= 0 AND lifetime_spent >= 0)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """,
            """
            CREATE TABLE IF NOT EXISTS ai_coin_transactions (
              id              BIGINT       NOT NULL AUTO_INCREMENT,
              wallet_id       BIGINT       NOT NULL,
              user_id         BIGINT       NOT NULL,
              type            VARCHAR(30)  NOT NULL,
              amount          INT          NOT NULL,
              balance_after   INT          NOT NULL,
              trip_id         BIGINT       NULL,
              idempotency_key VARCHAR(100) NOT NULL,
              note            VARCHAR(300) NULL,
              created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
              updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
              PRIMARY KEY (id),
              UNIQUE KEY uk_ai_coin_tx_idempotency (idempotency_key),
              KEY idx_ai_coin_tx_user_time (user_id, created_at),
              KEY idx_ai_coin_tx_type_time (type, created_at),
              CONSTRAINT fk_ai_coin_tx_wallets FOREIGN KEY (wallet_id) REFERENCES ai_wallets (id) ON DELETE CASCADE,
              CONSTRAINT fk_ai_coin_tx_users   FOREIGN KEY (user_id)   REFERENCES users (id) ON DELETE CASCADE,
              CONSTRAINT fk_ai_coin_tx_trips   FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE SET NULL
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """,
            """
            CREATE TABLE IF NOT EXISTS ai_itinerary_ratings (
              id              BIGINT        NOT NULL AUTO_INCREMENT,
              trip_id         BIGINT        NOT NULL,
              user_id         BIGINT        NOT NULL,
              overall_stars   TINYINT       NOT NULL,
              route_stars     TINYINT       NOT NULL,
              budget_stars    TINYINT       NOT NULL,
              interest_stars  TINYINT       NOT NULL,
              feedback_tags   VARCHAR(200)  NULL,
              comment         VARCHAR(1000) NOT NULL,
              rewarded_coins  INT           NOT NULL DEFAULT 0,
              created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
              updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
              PRIMARY KEY (id),
              UNIQUE KEY uk_ai_itinerary_ratings_trip_user (trip_id, user_id),
              CONSTRAINT fk_ai_itinerary_ratings_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
              CONSTRAINT fk_ai_itinerary_ratings_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """,
            """
            CREATE TABLE IF NOT EXISTS ai_place_reviews (
              id                   BIGINT        NOT NULL AUTO_INCREMENT,
              trip_id              BIGINT        NOT NULL,
              activity_id          BIGINT        NULL,
              google_place_id      VARCHAR(100)  NOT NULL,
              place_name           VARCHAR(200)  NOT NULL,
              user_id              BIGINT        NOT NULL,
              stars                TINYINT       NOT NULL,
              actual_cost_per_head DECIMAL(12,0) NULL,
              actual_visit_minutes SMALLINT      NULL,
              comment              VARCHAR(1000) NOT NULL,
              rewarded_coins       INT           NOT NULL DEFAULT 0,
              created_at           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
              updated_at           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
              PRIMARY KEY (id),
              UNIQUE KEY uk_ai_place_reviews_trip_place_user (trip_id, google_place_id, user_id),
              KEY idx_ai_place_reviews_place (google_place_id),
              CONSTRAINT fk_ai_place_reviews_trips      FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
              CONSTRAINT fk_ai_place_reviews_activities FOREIGN KEY (activity_id) REFERENCES activities (id) ON DELETE SET NULL,
              CONSTRAINT fk_ai_place_reviews_users      FOREIGN KEY (user_id)     REFERENCES users (id) ON DELETE CASCADE
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """
    );

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof DataSource ds) {
            try (Connection con = ds.getConnection()) {
                String product = con.getMetaData().getDatabaseProductName();
                if (product != null && product.toLowerCase().contains("mysql")) {
                    try (Statement st = con.createStatement()) {
                        for (String ddl : DDLS) {
                            st.execute(ddl);
                        }
                        try {
                            st.execute("ALTER TABLE ai_coin_transactions DROP CHECK chk_ai_coin_tx_type");
                        } catch (Exception ignored) {
                            // Constraint may not exist on auto-created tables
                        }
                        try {
                            st.execute("""
                                    ALTER TABLE ai_coin_transactions ADD CONSTRAINT chk_ai_coin_tx_type CHECK (type IN (
                                      'SIGNUP_BONUS', 'REWARD_ID_VERIFY', 'DAILY_CHECKIN',
                                      'AI_GENERATE', 'AI_REGENERATE', 'AI_FIX_SUGGEST', 'AI_REFUND',
                                      'REWARD_ITINERARY_RATE', 'REWARD_PLACE_REVIEW', 'REWARD_COMPANION_RATE', 'REWARD_SHARE_TRIP',
                                      'ADMIN_ADJUST'
                                    ))
                                    """);
                        } catch (Exception ignored) {
                        }
                    }
                    log.info("Verified AI Coin & Feedback schema tables on MySQL");
                }
            } catch (Exception e) {
                log.debug("Skipped automatic AI Coin DDL check: {}", e.getMessage());
            }
        }
        return bean;
    }
}
