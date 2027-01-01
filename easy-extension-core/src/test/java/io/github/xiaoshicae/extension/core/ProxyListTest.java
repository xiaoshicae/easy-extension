package io.github.xiaoshicae.extension.core;

import io.github.xiaoshicae.extension.core.Fixtures.*;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.core.exception.ResolutionException.Reason;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What a caller sees through {@code proxyAll(...)}: a list that follows the binding and can only be read.
 */
public class ProxyListTest {

    private final ExtensionContext<Param> context = Fixtures.base().business(new RetailBusiness()).business(new FreshBusiness()).build();

    @Test
    public void testProxyAllIsAListViewOfTheCurrentBinding() {
        List<Pay> all = context.proxyAll(Pay.class);

        // no binding: only toString is safe, e.g. for logging
        assertEquals("ExtensionProxyList[" + Pay.class.getName() + "]", all.toString());
        ResolutionException e = assertThrows(ResolutionException.class, all::size);
        assertEquals(Reason.NO_BINDING, e.reason());

        try (Binding ignored = context.bind(Param.of("fresh", "alipay"))) {
            assertEquals(3, all.size());
            assertEquals(List.of("ability-alipay", "fresh-pay", "default-pay"), all.stream().map(Pay::pay).toList());
            assertEquals("fresh-pay", all.get(1).pay());
            // it behaves like the list it reflects
            assertEquals(context.all(Pay.class), all);
            assertEquals(context.all(Pay.class).hashCode(), all.hashCode());
            assertThrows(UnsupportedOperationException.class, () -> all.add(new DefaultPay()));
        }
        try (Binding ignored = context.bind(Param.of("retail"))) {
            assertEquals(2, all.size());
        }
    }

    @Test
    public void testProxyAllListOperationsWorkOnOneSnapshot() {
        List<Pay> all = context.proxyAll(Pay.class);

        try (Binding b = context.bind(Param.of("retail"))) {
            Pay first = all.get(0);
            assertTrue(all.contains(first));
            assertEquals(0, all.indexOf(first));
            assertEquals(all.size() - 1, all.lastIndexOf(all.get(all.size() - 1)));
            assertEquals(context.current().all(Pay.class), all);
            assertEquals(context.current().all(Pay.class).hashCode(), all.hashCode());
            assertEquals(all.size(), all.subList(0, all.size()).size());
            assertEquals(all.size(), all.toArray().length);
            assertTrue(all.containsAll(List.of(first)));

            Pay last = all.get(1);
            Pay stranger = new DefaultPay();
            assertEquals(1, all.indexOf(last));
            assertFalse(all.contains(stranger));
            assertFalse(all.containsAll(List.of(first, stranger)));
            assertArrayEquals(new Pay[]{first, last}, all.toArray(new Pay[0]));
            assertSame(last, all.listIterator(1).next());
            List<Pay> visited = new ArrayList<>();
            all.forEach(visited::add);
            assertEquals(List.of(first, last), visited);
            assertEquals(visited.toString(), all.toString());
            assertNotEquals(List.of(first), all);
            assertEquals(all, visited, "in both directions");
            assertNotEquals(all, List.of(first));
        }
    }

    @Test
    public void testAnIteratorAndAStreamKeepWhatTheyStartedWith() {
        List<Pay> all = context.proxyAll(Pay.class);
        List<Iterator<Pay>> opened = new ArrayList<>();
        context.runWith(Param.of("fresh", "alipay"), () -> opened.addAll(List.of(all.iterator(), all.stream().iterator())));

        for (Iterator<Pay> iterator : opened) { // read after the binding has ended, e.g. by a response written lazily
            List<String> seen = new ArrayList<>();
            iterator.forEachRemaining(pay -> seen.add(pay.pay()));
            assertEquals(List.of("ability-alipay", "fresh-pay", "default-pay"), seen);
        }
    }

    @Test
    public void testProxyAllCanOnlyBeRead() {
        List<Pay> all = context.proxyAll(Pay.class);

        context.runWith(Param.of("retail"), () -> {
            assertThrows(UnsupportedOperationException.class, () -> all.set(0, new DefaultPay()));
            assertThrows(UnsupportedOperationException.class, () -> all.remove(0));
            assertThrows(UnsupportedOperationException.class, () -> all.removeIf(pay -> true));
            assertThrows(UnsupportedOperationException.class, () -> all.replaceAll(pay -> pay));
            assertThrows(UnsupportedOperationException.class, () -> all.sort((a, b) -> -1));
            assertThrows(UnsupportedOperationException.class, all::clear);
            assertEquals(List.of("retail-pay", "default-pay"), all.stream().map(Pay::pay).toList());
        });
    }
}
