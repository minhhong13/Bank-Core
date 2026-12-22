package vn.bankcore.readonly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

class ReadOnlyScopeContractTest {
    @Test void supplementalContractParsesAndReferencesResolve() throws Exception {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Map<?, ?> document;
        try (var input = Files.newInputStream(Path.of("read-only-scope-openapi.yaml"))) {
            document = new Yaml(new SafeConstructor(options)).load(input);
        }
        assertEquals("3.1.0", document.get("openapi"));
        Map<?, ?> paths = (Map<?, ?>) document.get("paths");
        assertTrue(paths.containsKey("/read-only/identity"));
        assertTrue(paths.containsKey("/read-only/session"));
        assertTrue(paths.containsKey("/read-only/reports/{report}"));
        checkReferences(document, document);
    }

    private static void checkReferences(Object node, Map<?, ?> document) {
        if (node instanceof Map<?, ?> map) {
            if (map.get("$ref") instanceof String ref) {
                assertTrue(ref.startsWith("#/"));
                Object target = document;
                for (String key : ref.substring(2).split("/")) {
                    assertTrue(target instanceof Map<?, ?>, ref);
                    target = ((Map<?, ?>) target).get(key);
                }
                assertNotNull(target, ref);
            }
            map.values().forEach(value -> checkReferences(value, document));
        } else if (node instanceof List<?> list) {
            list.forEach(value -> checkReferences(value, document));
        }
    }
}
