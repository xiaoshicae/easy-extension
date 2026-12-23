package io.github.xiaoshicae.extension.intellij.tree;

import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiClass;
import io.github.xiaoshicae.extension.intellij.tree.ExtensionNode.Kind;
import io.github.xiaoshicae.extension.intellij.util.EasyExtensionAnnotations;
import io.github.xiaoshicae.extension.intellij.util.PsiSearchUtil;

import javax.swing.tree.DefaultMutableTreeNode;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 某个扩展点的解析树：每个业务一个节点，其下是按优先级排列的解析链；默认实现排在最后。须在 read action 中调用。
 */
public final class ResolutionTree {

    private ResolutionTree() {
    }

    /**
     * 把扩展点的解析树添加到 parent 下。
     *
     * @return 参与该扩展点解析的业务数
     */
    public static int addTo(DefaultMutableTreeNode parent, PsiClass extensionPoint, Collection<PsiClass> businesses) {
        Set<String> implQNames = new HashSet<>();
        PsiClass defaultImpl = null;
        for (PsiClass impl : PsiSearchUtil.findExtensionPointImplementations(extensionPoint)) {
            implQNames.add(impl.getQualifiedName());
            if (PsiSearchUtil.hasAnnotation(impl, EasyExtensionAnnotations.DEFAULT_IMPLEMENTATION)) {
                defaultImpl = impl;
            }
        }

        int businessCount = 0;
        for (PsiClass business : businesses) {
            PsiAnnotation annotation = business.getAnnotation(EasyExtensionAnnotations.BUSINESS);
            if (annotation == null) {
                continue;
            }
            List<PsiSearchUtil.ChainEntry> chain = PsiSearchUtil.resolveBusinessChain(business, annotation, implQNames);
            if (!chain.isEmpty()) {
                parent.add(businessNode(business, annotation, chain));
                businessCount++;
            }
        }

        if (defaultImpl != null) {
            parent.add(new ExtensionNode("[Default] " + nameOf(defaultImpl), defaultImpl, Kind.DEFAULT_IMPL).toTreeNode());
        }
        return businessCount;
    }

    private static DefaultMutableTreeNode businessNode(PsiClass business, PsiAnnotation annotation,
                                                       List<PsiSearchUtil.ChainEntry> chain) {
        String code = PsiSearchUtil.getAnnotationStringValue(annotation, "code");
        String text = code == null ? nameOf(business) : String.format("%s (code: %s)", nameOf(business), code);
        DefaultMutableTreeNode node = new ExtensionNode(text, business, Kind.BUSINESS).toTreeNode();
        for (int i = 0; i < chain.size(); i++) {
            PsiSearchUtil.ChainEntry entry = chain.get(i);
            String entryText = String.format("%d. %s (%s, position: %d)", i + 1, nameOf(entry.psiClass()),
                    entry.mountedAbility() ? "mounted" : "own impl", entry.position());
            node.add(new ExtensionNode(entryText, entry.psiClass(),
                    entry.mountedAbility() ? Kind.ABILITY : Kind.BUSINESS).toTreeNode());
        }
        return node;
    }

    private static String nameOf(PsiClass psiClass) {
        return Objects.requireNonNullElse(psiClass.getName(), "?");
    }
}
