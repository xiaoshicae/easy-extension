package io.github.xiaoshicae.extension.intellij.tree;

import com.intellij.icons.AllIcons;
import com.intellij.pom.Navigatable;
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

    /** 当前选中节点的跳转目标；没有选中或不可跳转时返回 null。 */
    public static Navigatable selectedTarget(Tree tree) {
        var path = tree.getSelectionPath();
        if (path != null && path.getLastPathComponent() instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof ExtensionNode data
                && data.psiClass() instanceof Navigatable target && target.canNavigate()) {
            return target;
        }
        return null;
    }

    @Override
    public String toString() {
        return text;
    }
}
