package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.trace.ResolveTrace;

/**
 * One active member (the business or a matched ability) of a resolution chain.
 */
record ChainItem(String code, ResolveTrace.EntryType type, int position, Provider provider) {
}
