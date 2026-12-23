package io.github.xiaoshicae.extension.intellij.tree;

import com.intellij.ui.JBColor;

import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.Component;

public class ExtensionNodeRenderer extends DefaultTreeCellRenderer {

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel, boolean expanded,
                                                  boolean leaf, int row, boolean hasFocus) {
        super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
        if (value instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof ExtensionNode data) {
            setIcon(data.kind().icon);
            if (data.kind() == ExtensionNode.Kind.INFO) {
                setForeground(JBColor.GRAY);
            }
        }
        return this;
    }
}
