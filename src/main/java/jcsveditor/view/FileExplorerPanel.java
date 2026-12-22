package jcsveditor.view;

import jcsveditor.model.DocumentType;

import javax.swing.ImageIcon;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;

/**
 * Lazy-loading filesystem tree showing directories and supported files ({@code .csv}, {@code .txt}, {@code .parquet}).
 */
public final class FileExplorerPanel extends JPanel {
    private final JTree fileTree;
    private final DefaultTreeModel treeModel;

    public FileExplorerPanel(Consumer<Path> onFileSelected) {
        setLayout(new BorderLayout());

        DefaultMutableTreeNode root = new DefaultMutableTreeNode("File System");
        File[] roots = File.listRoots();
        if (roots != null) {
            for (File drive : roots) {
                DefaultMutableTreeNode node = new DefaultMutableTreeNode(new FileNode(drive));
                node.add(new DefaultMutableTreeNode(Boolean.TRUE));
                root.add(node);
            }
        }

        this.treeModel = new DefaultTreeModel(root);
        this.fileTree = new JTree(treeModel);
        fileTree.setShowsRootHandles(true);
        fileTree.setEditable(false);
        fileTree.setCellRenderer(new FileTreeCellRenderer());

        fileTree.addTreeWillExpandListener(new TreeWillExpandListener() {
            @Override
            public void treeWillExpand(TreeExpansionEvent event) {
                TreePath path = event.getPath();
                if (path.getPathCount() <= 1) {
                    return;
                }
                DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
                if (node.getUserObject() instanceof FileNode fileNode) {
                    fileNode.expand(node);
                    treeModel.reload(node);
                }
            }

            @Override
            public void treeWillCollapse(TreeExpansionEvent event) {
                // No-op
            }
        });

        fileTree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() != 2) {
                    return;
                }
                Object selected = fileTree.getLastSelectedPathComponent();
                if (!(selected instanceof DefaultMutableTreeNode node)) {
                    return;
                }
                if (node.getUserObject() instanceof FileNode fileNode) {
                    File file = fileNode.file();
                    if (file.isFile() && DocumentType.isSupportedFile(file.toPath())) {
                        onFileSelected.accept(file.toPath());
                        fileTree.clearSelection();
                    }
                }
            }
        });

        add(new JScrollPane(fileTree), BorderLayout.CENTER);
    }

    private record FileNode(File file) {
        @Override
        public String toString() {
            return !file.getName().isEmpty() ? file.getName() : file.getPath();
        }

        boolean hasVisibleChildren() {
            File[] files = file.listFiles();
            if (files == null) {
                return false;
            }
            for (File child : files) {
                if (child.isDirectory() || DocumentType.isSupportedFile(child.toPath())) {
                    return true;
                }
            }
            return false;
        }

        void expand(DefaultMutableTreeNode parent) {
            if (parent.getChildCount() == 0) {
                return;
            }
            DefaultMutableTreeNode firstChild = (DefaultMutableTreeNode) parent.getFirstChild();
            if (!(firstChild.getUserObject() instanceof Boolean)) {
                return; // Already expanded
            }
            parent.removeAllChildren();

            File[] files = file.listFiles();
            if (files == null) {
                return;
            }
            Arrays.sort(files, Comparator
                    .comparing((File f) -> !f.isDirectory())
                    .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));

            for (File child : files) {
                if (!(child.isDirectory() || DocumentType.isSupportedFile(child.toPath()))) {
                    continue;
                }
                FileNode childNodeData = new FileNode(child);
                DefaultMutableTreeNode childNode = new DefaultMutableTreeNode(childNodeData);
                parent.add(childNode);
                if (child.isDirectory() && childNodeData.hasVisibleChildren()) {
                    childNode.add(new DefaultMutableTreeNode(Boolean.TRUE));
                }
            }
        }
    }

    private static final class FileTreeCellRenderer extends DefaultTreeCellRenderer {
        private final ImageIcon folderIcon = IconLoader.load("folder.gif");
        private final ImageIcon expandedFolderIcon = IconLoader.load("expandedfolder.gif");
        private final ImageIcon csvIcon = IconLoader.load("csv.png");
        private final ImageIcon txtIcon = IconLoader.load("txt.png");
        private final ImageIcon parquetIcon = IconLoader.load("parquet.png");

        @Override
        public Component getTreeCellRendererComponent(
                JTree tree, Object value, boolean sel, boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) value;
            Object userObject = node.getUserObject();

            if (userObject instanceof Boolean) {
                setText("Loading...");
                return this;
            }

            if (userObject instanceof FileNode fileNode) {
                setText(fileNode.toString());
                File f = fileNode.file();
                if (f.isDirectory()) {
                    setIcon(expanded ? expandedFolderIcon : folderIcon);
                } else {
                    DocumentType.fromFileName(f.getName()).ifPresentOrElse(type -> {
                        switch (type) {
                            case CSV -> setIcon(csvIcon);
                            case TEXT -> setIcon(txtIcon);
                            case PARQUET -> setIcon(parquetIcon);
                        }
                    }, () -> setIcon(folderIcon));
                }
            } else {
                setText(String.valueOf(userObject));
                setIcon(expanded ? expandedFolderIcon : folderIcon);
            }
            return this;
        }
    }
}
