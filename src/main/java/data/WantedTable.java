package dev.politycraft.data;

import dev.politycraft.model.WantedEntry;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public final class WantedTable {
   private static final Logger LOG = Logger.getLogger(WantedTable.class.getName());

   private WantedTable() {
   }

   public static void create(Connection connection) throws SQLException {
      try (Statement statement = connection.createStatement()) {
         statement.execute(
            "CREATE TABLE IF NOT EXISTS wanted (\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    player_id TEXT NOT NULL,\n    expires_at INTEGER NOT NULL,\n    PRIMARY KEY (polity_id, player_id)\n)\n"
         );
      }
   }

   public static List<WantedEntry> load(Connection connection) throws SQLException {
      List<WantedEntry> rows = new ArrayList<>();

      try (
         Statement statement = connection.createStatement();
         ResultSet result = statement.executeQuery("SELECT polity_id, player_id, expires_at FROM wanted");
      ) {
         while (result.next()) {
            String rawPlayerId = result.getString("player_id");
            try {
               rows.add(new WantedEntry(result.getLong("polity_id"), UUID.fromString(rawPlayerId), result.getLong("expires_at")));
            } catch (IllegalArgumentException exception) {
               LOG.warning("Skipping wanted row with invalid player id: " + rawPlayerId);
            }
         }
      }

      return rows;
   }

   public static void save(Connection connection, long polityId, UUID playerId, long expiresAt) throws SQLException {
      try (PreparedStatement upsert = connection.prepareStatement(
            "INSERT INTO wanted (polity_id, player_id, expires_at)\nVALUES (?, ?, ?)\nON CONFLICT(polity_id, player_id) DO UPDATE SET expires_at = excluded.expires_at\n"
         )) {
         upsert.setLong(1, polityId);
         upsert.setString(2, playerId.toString());
         upsert.setLong(3, expiresAt);
         upsert.executeUpdate();
      }
   }

   public static void delete(Connection connection, long polityId, UUID playerId) throws SQLException {
      try (PreparedStatement delete = connection.prepareStatement("DELETE FROM wanted WHERE polity_id = ? AND player_id = ?")) {
         delete.setLong(1, polityId);
         delete.setString(2, playerId.toString());
         delete.executeUpdate();
      }
   }
}
