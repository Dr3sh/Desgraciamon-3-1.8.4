package net.desgraciamon.guilds;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class GuildBackupManager {
   private static final Logger LOGGER = LoggerFactory.getLogger("desgraciamon-guilds-backup");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   private static final ZoneId BACKUP_ZONE = ZoneId.of("America/Caracas");
   private static final DateTimeFormatter FILE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
   private static final Pattern BACKUP_FILE_PATTERN = Pattern.compile("^backup_(\\d+)_.*\\.json$");
   private static final int MAX_BACKUPS = 20;
   private static final int[] BACKUP_HOURS = new int[]{0, 6, 12, 18};

   private final MinecraftServer server;
   private final GuildStorage storage;
   private final GuildPCManager pcManager;
   private final Path backupDir;

   private int tickCounter = 0;
   private long nextBackupEpochMillis;

   GuildBackupManager(MinecraftServer server, GuildStorage storage, GuildPCManager pcManager) {
      this.server = server;
      this.storage = storage;
      this.pcManager = pcManager;
      this.backupDir = server.getServerDirectory().resolve("desgraciamon-guilds-backups");
      this.nextBackupEpochMillis = computeNextSlotMillis(System.currentTimeMillis());
   }

   void tick() {
      if (++this.tickCounter < 20) {
         return;
      }
      this.tickCounter = 0;
      long now = System.currentTimeMillis();
      if (now >= this.nextBackupEpochMillis) {
         this.nextBackupEpochMillis = computeNextSlotMillis(now + 1000L);
         this.runBackup();
      }
   }

   void runBackup() {
      try {
         Files.createDirectories(this.backupDir);
         List<BackupFileInfo> existing = listBackups();
         int nextSeq = 1;
         for (BackupFileInfo info : existing) {
            if (info.sequence >= nextSeq) {
               nextSeq = info.sequence + 1;
            }
         }

         ZonedDateTime now = ZonedDateTime.ofInstant(Instant.now(), BACKUP_ZONE);
         BackupSnapshot snapshot = new BackupSnapshot();
         snapshot.sequence = nextSeq;
         snapshot.createdAt = now.toString();
         snapshot.guilds = new ArrayList<>();

         for (GuildStorage.Guild guild : this.storage.guilds()) {
            if (guild == null) continue;
            GuildBackupEntry entry = new GuildBackupEntry();
            entry.guildId = guild.guildId;
            entry.name = guild.name;
            entry.disbanded = guild.disbanded;
            entry.vaultItems = new ArrayList<>(27);

            synchronized (guild) {
               NonNullList<ItemStack> vault = guild.getVault();
               for (int i = 0; i < 27; i++) {
                  ItemStack stack = i < vault.size() ? vault.get(i) : ItemStack.EMPTY;
                  if (stack != null && !stack.isEmpty()) {
                     try {
                        Tag tag = stack.save(this.server.registryAccess());
                        entry.vaultItems.add(tag.toString());
                     } catch (Exception ex) {
                        entry.vaultItems.add("");
                     }
                  } else {
                     entry.vaultItems.add("");
                  }
               }
            }

            entry.storedPokemon = this.pcManager != null
               ? this.pcManager.serializeGuildPC(guild)
               : (guild.storedPokemon == null ? null : guild.storedPokemon.deepCopy());

            snapshot.guilds.add(entry);
         }

         String fileName = String.format("backup_%04d_%s.json", nextSeq, FILE_TIME_FORMAT.format(now));
         Path target = this.backupDir.resolve(fileName);
         Path temp = this.backupDir.resolve(fileName + ".tmp");
         Files.writeString(temp, GSON.toJson(snapshot));
         try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (IOException atomicUnsupported) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
         }

         pruneOldBackups();
         LOGGER.info("Saved guild backup {} ({} guilds)", fileName, snapshot.guilds.size());
      } catch (Exception ex) {
         LOGGER.error("Failed to create guild inventory/PC backup", ex);
      }
   }

   private void pruneOldBackups() throws IOException {
      List<BackupFileInfo> files = listBackups();
      while (files.size() > MAX_BACKUPS) {
         BackupFileInfo oldest = files.remove(0);
         Files.deleteIfExists(oldest.path);
      }
   }

   private List<BackupFileInfo> listBackups() throws IOException {
      List<BackupFileInfo> result = new ArrayList<>();
      if (!Files.isDirectory(this.backupDir)) {
         return result;
      }
      try (Stream<Path> stream = Files.list(this.backupDir)) {
         stream.filter(Files::isRegularFile).forEach(path -> {
            String name = path.getFileName().toString();
            Matcher m = BACKUP_FILE_PATTERN.matcher(name);
            if (m.matches()) {
               int seq = 0;
               try {
                  seq = Integer.parseInt(m.group(1));
               } catch (NumberFormatException ignored) {}
               long modified = 0L;
               try {
                  modified = Files.getLastModifiedTime(path).toMillis();
               } catch (IOException ignored) {}
               result.add(new BackupFileInfo(path, seq, modified));
            }
         });
      }
      result.sort(Comparator.comparingInt((BackupFileInfo f) -> f.sequence).thenComparingLong(f -> f.lastModified));
      return result;
   }

   private static long computeNextSlotMillis(long afterMillis) {
      ZonedDateTime now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(afterMillis), BACKUP_ZONE);
      ZonedDateTime baseToday = now.toLocalDate().atStartOfDay(BACKUP_ZONE);
      for (int hour : BACKUP_HOURS) {
         ZonedDateTime candidate = baseToday.withHour(hour);
         if (candidate.toInstant().toEpochMilli() > afterMillis) {
            return candidate.toInstant().toEpochMilli();
         }
      }
      return baseToday.plusDays(1).withHour(BACKUP_HOURS[0]).toInstant().toEpochMilli();
   }

   private static final class BackupFileInfo {
      final Path path;
      final int sequence;
      final long lastModified;

      BackupFileInfo(Path path, int sequence, long lastModified) {
         this.path = path;
         this.sequence = sequence;
         this.lastModified = lastModified;
      }
   }

   private static final class BackupSnapshot {
      int sequence;
      String createdAt;
      List<GuildBackupEntry> guilds;
   }

   private static final class GuildBackupEntry {
      String guildId;
      String name;
      boolean disbanded;
      List<String> vaultItems;
      JsonObject storedPokemon;
   }
}
