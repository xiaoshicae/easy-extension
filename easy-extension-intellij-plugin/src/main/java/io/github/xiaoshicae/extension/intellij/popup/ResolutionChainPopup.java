package io.github.xiaoshicae.extension.intellij.popup;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Computable;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.pom.Navigatable;
import com.intellij.psi.PsiClass;
import com.intellij.ui.awt.RelativePoint;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.treeStructure.Tree;
import io.github.xiaoshicae.extension.intellij.tree.ExtensionNode;
import io.github.xiaoshicae.extension.intellij.tree.ExtensionNodeRenderer;
import io.github.xiaoshicae.extension.intellij.tree.ResolutionTree;
import io.github.xiaoshicae.extension.intellij.util.PsiSearchUtil;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Custom popup that shows the extension point resolution chain grouped by Business.
 */
public final class ResolutionChainPopup {

    private ResolutionChainPopup() {
    }

    public static void show(PsiClass extensionPointClass, MouseEvent mouseEvent) {
        Project project = extensionPointClass.getProject();

        DefaultMutableTreeNode root = ApplicationManager.getApplication().runReadAction((Computable<DefaultMutableTreeNode>) () -> {
            DefaultMutableTreeNode r = new DefaultMutableTreeNode("root");
            ResolutionTree.addTo(r, extensionPointClass, PsiSearchUtil.findAllBusinesses(project));
            return r;
        });

        Tree tree = new Tree(new DefaultTreeModel(root));
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setCellRenderer(new ExtensionNodeRenderer());

        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }

        JBScrollPane scrollPane = new JBScrollPane(tree);
        Dimension treePreferred = tree.getPreferredSize();
        int width = Math.max(Math.min(treePreferred.width + 40, 600), 250);
        int height = Math.max(Math.min(treePreferred.height + 10, 400), 50);
        scrollPane.setPreferredSize(new Dimension(width, height));

        JBPopup popup = JBPopupFactory.getInstance()
                .createComponentPopupBuilder(scrollPane, tree)
                .setTitle("Implementations of " + extensionPointClass.getName())
                .setMovable(true)
                .setResizable(true)
                .setRequestFocus(true)
                .createPopup();

        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    Navigatable target = ExtensionNode.selectedTarget(tree);
                    if (target != null) {
                        popup.cancel();
                        target.navigate(true);
                    }
                }
            }
        });

        popup.show(new RelativePoint(mouseEvent));
    }
}
