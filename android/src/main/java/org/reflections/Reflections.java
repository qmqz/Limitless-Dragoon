package org.reflections;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.events.EventListener;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * Android replacement for org.reflections.Reflections. Runtime bytecode
 * scanning cannot work over Android dex, so the generateAnnotationIndex Gradle
 * task scans the staged upstream sources for modloader annotations
 * (org.legendofdragoon.modloader.*, currently {@code @Mod} and
 * {@code @EventListener}) and writes META-INF/sc/annotation-index.txt into
 * shared-classes.jar. This class serves getTypesAnnotatedWith from that index,
 * keeping org.legendofdragoon:mod-loader's ModManager/EventManager untouched.
 */
public class Reflections {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Reflections.class);
  private static final String INDEX_RESOURCE = "META-INF/sc/annotation-index.txt";
  private static Set<Class<?>> staticListeners;

  public Reflections(final Configuration configuration) {
  }

  public Set<Class<?>> getTypesAnnotatedWith(final Class<? extends Annotation> annotation) {
    return readTypes(annotation);
  }

  // EventManager.initialize scans with a null receiver. Instance handlers are
  // registered by the mods themselves, only when enabled. The APK's class
  // index is immutable across campaign changes, unlike the event bindings.
  private static boolean hasStaticListener(final Class<?> type) {
    for(final Method method : type.getDeclaredMethods()) {
      if(Modifier.isStatic(method.getModifiers()) && method.isAnnotationPresent(EventListener.class)) {
        return true;
      }
    }
    return false;
  }

  private static synchronized Set<Class<?>> readTypes(final Class<? extends Annotation> annotation) {
    final boolean listeners = annotation == EventListener.class;
    if(listeners && staticListeners != null) {
      return new HashSet<>(staticListeners);
    }

    final Set<Class<?>> types = new HashSet<>();
    final ClassLoader loader = Reflections.class.getClassLoader();
    final String prefix = annotation.getName() + ':';

    final InputStream in = loader.getResourceAsStream(INDEX_RESOURCE);
    if(in == null) {
      LOGGER.warn("Annotation index resource %s not found; no annotated types returned", INDEX_RESOURCE);
      return types;
    }

    try(final BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      for(String line; (line = reader.readLine()) != null;) {
        if(line.startsWith(prefix)) {
          final String name = line.substring(prefix.length()).trim();
          try {
            final Class<?> type = Class.forName(name, false, loader);
            if(!listeners || hasStaticListener(type)) {
              types.add(type);
            }
          } catch(final ClassNotFoundException e) {
            LOGGER.warn("Indexed class %s not found", name);
          }
        }
      }
    } catch(final IOException e) {
      LOGGER.warn("Failed to read annotation index", e);
      return types;
    }

    if(listeners) {
      staticListeners = new HashSet<>(types);
    }
    return types;
  }
}
