package vn.bankcore.readapi.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class PageResponseTest {
    @Test
    void rejectsInvalidPageMetadataAndCopiesItems() {
        assertThrows(IllegalArgumentException.class, () -> new PageResponse<>(List.of(), -1, 20, 0));
        assertThrows(IllegalArgumentException.class, () -> new PageResponse<>(List.of(), 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PageResponse<>(List.of(), 0, 20, -1));
        assertThrows(IllegalArgumentException.class, () -> new PageResponse<>(List.of(1, 2), 0, 1, 2));

        var source = new java.util.ArrayList<>(List.of(1));
        var page = new PageResponse<>(source, 0, 1, 1);
        source.add(2);
        assertEquals(List.of(1), page.items());
    }
}
