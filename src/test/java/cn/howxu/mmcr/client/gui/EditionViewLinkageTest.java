package cn.howxu.mmcr.client.gui;

import cn.howxu.mmcr.test.TestBootstrap;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verify direct class linkage without rewriting any dependency. This is not a game launch. */
class EditionViewLinkageTest {
    @BeforeAll static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
    }

    @Test void ordinaryScreensDoNotNeedJeiAeOrLdlib() throws Exception {
        verify(List.of("cn.howxu.mmcr.client.gui.MachineControllerScreen",
                "cn.howxu.mmcr.client.gui.FactoryControllerScreen",
                "cn.howxu.mmcr.client.gui.AbstractScrollableTextScreen",
                "cn.howxu.mmcr.client.gui.RecipePoolDisplayName",
                "cn.howxu.mmcr.client.gui.BlueprintScreen",
                "cn.howxu.mmcr.client.model.RuntimeMachineModelRegistry"),
                List.of("mezz.jei.", "appeng.", "com.lowdragmc.", "dev.mmcrextra.api.client.ldlib2.",
                        "dev.eotp.edition.botanical.", "velrondevs.botania.", "com.hollingsworth.arsnouveau."));
    }

    @Test void sharedMenuAndAppearanceDescriptorsStayServerSafe() throws Exception {
        verify(List.of("cn.howxu.mmcr.internal.menu.FactoryControllerMenu",
                "cn.howxu.mmcr.internal.block.MachineControllerBlock"),
                List.of("net.minecraft.client.", "mezz.jei.", "com.lowdragmc.", "dev.eotp.edition.integration.spiritus.client.",
                        "dev.mmcrextra.api.client.ldlib2.", "velrondevs.botania."));
    }

    private void verify(List<String> roots, List<String> missing) throws Exception {
        var forbidden = new ArrayList<String>();
        var loader = new ClassLoader(getClass().getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (missing.stream().anyMatch(name::startsWith)) {
                    forbidden.add(name);
                    throw new ClassNotFoundException(name);
                }
                if (!roots.contains(name)) return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) {
                    var type = findLoadedClass(name);
                    if (type == null) {
                        try (var input = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                            if (input == null) throw new ClassNotFoundException(name);
                            var bytes = input.readAllBytes();
                            type = defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException e) {
                            throw new ClassNotFoundException(name, e);
                        }
                    }
                    if (resolve) resolveClass(type);
                    return type;
                }
            }
        };
        for (var root : roots) {
            var type = Class.forName(root, false, loader);
            type.getDeclaredFields();
            type.getDeclaredConstructors();
            type.getDeclaredMethods();
        }
        assertTrue(forbidden.isEmpty(), forbidden.toString());
    }
}
