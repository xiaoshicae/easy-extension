package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.catalog.MountInfo;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.core.exception.ResolutionException.Reason;
import io.github.xiaoshicae.extension.core.trace.ResolveTrace;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a request parameter into a {@link DefaultResolution}: pick the business, then evaluate the abilities it mounts.
 */
final class Resolver<T> {
    private static final Logger logger = LoggerFactory.getLogger(Resolver.class);

    private final Registry<T> registry;

    Resolver(Registry<T> registry) {
        this.registry = registry;
    }

    DefaultResolution<T> resolve(T param) {
        long start = System.nanoTime();
        Registry.BusinessEntry<T> business = selectBusiness(param);

        List<ChainItem> chain = new ArrayList<>();
        List<ResolveTrace.SkippedAbility> skipped = new ArrayList<>();
        if (business != null) {
            int position = 0;
            for (MountInfo mount : business.mounts()) {
                if (mount.isSelf()) {
                    chain.add(new ChainItem(business.code(), ResolveTrace.EntryType.BUSINESS, position, business.provider()));
                } else {
                    Registry.AbilityEntry<T> ability = registry.abilities().get(mount.abilityCode());
                    if (ability.matcher().match(param)) {
                        chain.add(new ChainItem(ability.code(), ResolveTrace.EntryType.ABILITY, position, ability.provider()));
                    } else {
                        skipped.add(new ResolveTrace.SkippedAbility(ability.code(), position, "ability.match() returned false"));
                    }
                }
                position++;
            }
        }

        List<ResolveTrace.ChainEntry> entries = chain.stream()
                .map(item -> new ResolveTrace.ChainEntry(item.code(), item.type(), item.position()))
                .toList();
        ResolveTrace trace = new ResolveTrace(business == null ? null : business.code(), entries, skipped,
                System.nanoTime() - start);
        if (logger.isDebugEnabled()) {
            logger.debug("[Easy Extension] resolved business [{}], chain {}, skipped abilities {}, cost {} ms",
                    trace.matchedBusinessCode(), trace.chain(), trace.skippedAbilities(), trace.costMillis());
        }
        return new DefaultResolution<>(registry, List.copyOf(chain), trace);
    }

    /**
     * One pass, every matcher asked once: several matches is an error in strict and non-strict mode alike. The list
     * of codes is only built once a second business matches.
     */
    private Registry.BusinessEntry<T> selectBusiness(T param) {
        Registry.BusinessEntry<T> selected = null;
        List<String> codes = null;
        for (Registry.BusinessEntry<T> business : registry.businesses().values()) {
            if (!business.matcher().match(param)) {
                continue;
            }
            if (selected == null) {
                selected = business;
                continue;
            }
            if (codes == null) {
                codes = new ArrayList<>();
                codes.add(selected.code());
            }
            codes.add(business.code());
        }
        if (codes != null) {
            throw new ResolutionException(Reason.MULTIPLE_BUSINESSES_MATCHED, String.format(
                    "multiple business found, matched business codes: [%s]; only one may match a request: narrow their match methods. "
                            + "If the param can already carry a business code, compare it first and work the business out only when it is empty",
                    String.join(", ", codes)));
        }
        return selected != null ? selected : noBusiness(param);
    }

    /**
     * The message may reach a remote caller: it names neither the param nor the registered codes, which go to the log.
     */
    private Registry.BusinessEntry<T> noBusiness(T param) {
        if (registry.strict()) {
            logger.debug("[Easy Extension] no business matched, registered business codes: {}", registry.businesses().keySet());
            throw new ResolutionException(Reason.NO_BUSINESS_MATCHED, String.format(
                    "no business matched: %s, %d business(es) registered; check what the param is built from and the match method "
                            + "of the business, or answer such calls with the default implementations: "
                            + "easy-extension.allow-unknown-business=true (without Spring: builder.strict(false))",
                    param == null ? "the matcher param is null" : "every match returned false", registry.businesses().size()));
        }
        return null;
    }
}
