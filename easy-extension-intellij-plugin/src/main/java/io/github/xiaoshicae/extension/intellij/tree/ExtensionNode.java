package io.github.xiaoshicae.extension.intellij.tree;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.psi.PsiClass;
import com.intellij.ui.treeStructure.Tree;
import io.github.xiaoshicae.extension.intellij.EasyExtensionIcons;

import javax.swing.Icon;
import javax.swing.tree.DefaultMutableTreeNode;

/**
 * 解析树中的一个节点。
 *
 * @param text     显示文本
 * @param psiClass 双击跳转的目标，提示类节点为 null
 * @param kind     节点类型，决定图标
 */
public record ExtensionNode(String text, PsiClass psiClass, Kind kind) {

    public enum Kind {
        EXTENSION_POINT(EasyExtensionIcons.EXTENSION_POINT),
        BUSINESS(EasyExtensionIcons.BUSINESS),
        ABILITY(EasyExtensionIcons.ABILITY),
        DEFAULT_IMPL(EasyExtensionIcons.DEFAULT_IMPL),
        INFO(AllIcons.General.Information);

        final Icon icon;

        Kind(Icon icon) {
            this.icon = icon;
        }
    }

    public DefaultMutableTreeNode toTreeNode() {
        return new DefaultMutableTreeNode(this);
    }

    /**
     * 跳转到当前选中节点的源码。
     * <p>
     * Swing 的事件回调里没有读权限，不能直接访问 PSI；{@code invokeLater} 会在 EDT 上带着所需的锁执行。
     *
     * @return 选中的节点是否有对应的类；没有选中或是提示类节点时返回 false
     */
    public static boolean navigateToSelected(Tree tree) {
        var path = tree.getSelectionPath();
        if (path != null && path.getLastPathComponent() instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof ExtensionNode data && data.psiClass() != null) {
            ApplicationManager.getApplication().invokeLater(data::navigate);
            return true;
        }
        return false;
    }

    private void navigate() {
        // 树可能已经过时：类被删除后不再跳转
        if (psiClass.isValid() && psiClass.canNavigate()) {
            psiClass.navigate(true);
        }
    }

    @Override
    public String toString() {
        return text;
    }
}
