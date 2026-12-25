package com.hybridac;

import com.hybridac.storage.CredentialsStorage.CredentialsRecord;
import com.hybridac.util.TaskUtil;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginCompatibilityTest {

    @Test
    void pluginDescriptorAndMainClassAreValid() throws Exception {
        Map<String, Object> descriptor = loadYaml("plugin.yml");
        assertEquals("HybridAC", descriptor.get("name"));
        assertEquals("com.hybridac.ACPlugin", descriptor.get("main"));
        assertEquals("1.16", String.valueOf(descriptor.get("api-version")));
        assertEquals(Boolean.TRUE, descriptor.get("folia-supported"));

        Class<?> mainClass = Class.forName(String.valueOf(descriptor.get("main")), false, getClass().getClassLoader());
        assertEquals(ACPlugin.class, mainClass);

        Map<?, ?> commands = (Map<?, ?>) descriptor.get("commands");
        assertNotNull(commands);
        assertTrue(commands.containsKey("hybridac"));
    }

    @Test
    void defaultConfigAndMenuMaterialsAreValid() throws Exception {
        Map<String, Object> config = loadYaml("config.yml");
        Map<?, ?> punishment = (Map<?, ?>) config.get("punishment");
        Map<?, ?> flags = (Map<?, ?>) punishment.get("flags");
        assertEquals(1, flags.size());
        assertEquals(List.of("kick %player% HybridAC detected cheats"), flags.get(1));
        assertFalse(flags.containsKey(2));
        assertFalse(flags.containsKey(3));

        Map<?, ?> menu = (Map<?, ?>) config.get("menu");
        Map<?, ?> items = (Map<?, ?>) menu.get("items");
        String headMaterial = String.valueOf(((Map<?, ?>) items.get("player-head")).get("material"));
        String borderMaterial = String.valueOf(((Map<?, ?>) items.get("border-item")).get("material"));
        assertNotNull(Material.matchMaterial(headMaterial));
        assertNotNull(Material.matchMaterial(borderMaterial));
    }

    @Test
    void messageBundlesParseAndEndpointsNormalize() throws Exception {
        Map<String, Object> ru = loadYaml("messages/ru.yml");
        Map<String, Object> en = loadYaml("messages/en.yml");
        assertTrue(ru.containsKey("alerts"));
        assertTrue(en.containsKey("alerts"));
        assertFalse(TaskUtil.isFolia());

        assertEquals("https://hybridac.ru", ACPlugin.extractGatewayBase("https://hybridac.ru/api/v1/ml/"));
        assertEquals("https://hybridac.ru", ACPlugin.extractGatewayBase("https://hybridac.ru/api/v1"));
        assertEquals("https://hybridac.ru/api/v1/ml", ACPlugin.normalizeMlEndpoint("https://hybridac.ru/api/v1/ml/infer/"));

        CredentialsRecord withBearer = new CredentialsRecord("key-1", "bearer-1", "srv", "pro", "mini", "https://hybridac.ru/api/v1/ml", 1L);
        CredentialsRecord withoutBearer = new CredentialsRecord("key-2", "", "srv", "pro", "mini", "https://hybridac.ru/api/v1/ml", 1L);
        assertEquals("bearer-1", withBearer.effectiveToken());
        assertEquals("key-2", withoutBearer.effectiveToken());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadYaml(String resourcePath) throws Exception {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            assertNotNull(stream, "Missing resource: " + resourcePath);
            String raw = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            Object loaded = new Yaml().load(raw);
            assertTrue(loaded instanceof Map<?, ?>);
            return (Map<String, Object>) loaded;
        }
    }
}
