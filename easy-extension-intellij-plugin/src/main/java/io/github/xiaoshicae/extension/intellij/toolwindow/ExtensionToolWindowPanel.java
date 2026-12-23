package io.github.xiaoshicae.extension.intellij.toolwindow;

import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionToolbar;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Computable;
import com.intellij.pom.Navigatable;
import com.intellij.psi.PsiClass;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.treeStructure.Tree;
import com.intellij.icons.AllIcons;
import io.github.xiaoshicae.extension.intellij.tree.ExtensionNode;
import io.github.xiaoshicae.extension.intellij.tree.ExtensionNodeRenderer;
import io.github.xiaoshicae.extension.intellij.tree.ResolutionTree;
import io.github.xiaoshicae.extension.intellij.util.PsiSearchUtil;
import org.jetbrains.annotations.NotNull;

import javax.swing.JPanel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.BorderLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Collection;

/**
 * 扩展点拓扑视图面板
 */
public class ExtensionToolWindowPanel extends JPanel {

    private final Project project;
    private final Tree tree;
    private final DefaultTreeModel treeModel;
    private final DefaultMutableTreeNode rootNode;

    public ExtensionToolWindowPanel(Project project) {
        super(new BorderLayout());
        this.project = project;

        rootNode = new DefaultMutableTreeNode("Easy Extension");
        treeModel = new DefaultTreeModel(rootNode);
        tree = new Tree(treeModel);
        tree.setCellRenderer(new ExtensionNodeRenderer());
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);

        // 双击导航到源码
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    navigateToSource();
                }
            }
        });

        // 工具栏
        ActionToolbar toolbar = createToolbar();
        toolbar.setTargetComponent(this);

        add(toolbar.getComponent(), BorderLayout.NORTH);
        add(new JBScrollPane(tree), BorderLayout.CENTER);

        // 异步初始加载，避免阻塞 EDT
        ApplicationManager.getApplication().invokeLater(this::refresh);
    }

    private ActionToolbar createToolbar() {
        DefaultActionGroup group = new DefaultActionGroup();
        group.add(new AnAction("Refresh", "Rescan extension points", AllIcons.Actions.Refresh) {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                refresh();
            }
        });
        group.add(new AnAction("Expand All", "Expand all nodes", AllIcons.Actions.Expandall) {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                expandAll();
            }
        });
        group.add(new AnAction("Collapse All", "Collapse all nodes", AllIcons.Actions.Collapseall) {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                collapseAll();
            }
        });
        return ActionManager.getInstance().createActionToolbar("EasyExtensionToolbar", group, true);
    }

    /**
     * 刷新扩展点拓扑树（PSI 读操作在后台线程，UI 更新回 EDT）
     */
    public void refresh() {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            DefaultMutableTreeNode newRoot = ApplicationManager.getApplication().runReadAction((Computable<DefaultMutableTreeNode>) () -> {
                DefaultMutableTreeNode root = new DefaultMutableTreeNode("Easy Extension");
                buildTree(root);
                return root;
            });

            // UI 操作必须在 EDT 上执行
            ApplicationManager.getApplication().invokeLater(() -> {
                rootNode.removeAllChildren();
                // 把新构建的子节点移到 rootNode 下
                while (newRoot.getChildCount() > 0) {
                    rootNode.add((DefaultMutableTreeNode) newRoot.getFirstChild());
                }
                treeModel.reload();
                expandAll();
            });
        });
    }

    private void buildTree(DefaultMutableTreeNode root) {
        Collection<PsiClass> extensionPoints = PsiSearchUtil.findAllExtensionPoints(project);
        if (extensionPoints.isEmpty()) {
            root.add(new ExtensionNode("No extension points found (ensure the project depends on easy-extension-core)",
                    null, ExtensionNode.Kind.INFO).toTreeNode());
            return;
        }

        Collection<PsiClass> businesses = PsiSearchUtil.findAllBusinesses(project);
        for (PsiClass extensionPoint : extensionPoints) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode();
            int businessCount = ResolutionTree.addTo(node, extensionPoint, businesses);
            node.setUserObject(new ExtensionNode(String.format("%s  [%d Business]", extensionPoint.getName(), businessCount),
                    extensionPoint, ExtensionNode.Kind.EXTENSION_POINT));
            root.add(node);
        }
    }

    private void navigateToSource() {
        Navigatable target = ExtensionNode.selectedTarget(tree);
        if (target != null) {
            target.navigate(true);
        }
    }

    private void expandAll() {
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }
    }

    private void collapseAll() {
        for (int i = tree.getRowCount() - 1; i >= 0; i--) {
            tree.collapseRow(i);
        }
    }
}
