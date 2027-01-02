package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.DeferredExtensionContext;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;

/** What is logged if a business or an ability answers for all the others, because it inherits {@code @DefaultImplementation}. */
final class InheritedDefaultWarning {

    private InheritedDefaultWarning() {
    }

    /** All warnings of the package while the action runs. */
    static List<String> warnings(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(DeferredExtensionContext.class.getPackageName());
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            action.run();
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
    }

    static String answersForAll(Class<?> type, Class<?> parent, Class<?>... points) {
        return "[Easy Extension] [" + type.getName() + "] is not only a business or an ability, but also the default implementation of "
                + Arrays.stream(points).map(Class::getName).toList() + " for all others, because it inherits @DefaultImplementation from ["
                + parent.getName() + "]. Add a default implementation that is neither, or put the annotation on the class itself if this is intended";
    }
}
