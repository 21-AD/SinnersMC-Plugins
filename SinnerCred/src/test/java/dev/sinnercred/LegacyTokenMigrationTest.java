package dev.sinnercred;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class LegacyTokenMigrationTest {
    @TempDir Path directory;

    @Test
    void refusesMalformedLegacyRecordsInsteadOfImportingAnEmptyDatabase() throws Exception {
        Path legacy = directory.resolve("credit-items.yml");
        Files.writeString(legacy, "records: invalid\n");
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class, CALLS_REAL_METHODS);
        Field file = SinnerCredPlugin.class.getDeclaredField("creditRecordFile");
        file.setAccessible(true);
        file.set(plugin, legacy.toFile());
        assertThrows(IllegalStateException.class, plugin::loadCreditRecords);
    }
}
