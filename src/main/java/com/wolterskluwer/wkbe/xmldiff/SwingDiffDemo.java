package com.wolterskluwer.wkbe.xmldiff;

import com.wolterskluwer.wkbe.xmldiff.engine.EventDiffEngine;
import com.wolterskluwer.wkbe.xmldiff.format.SwingDiffPanel;
import com.wolterskluwer.wkbe.xmldiff.model.EditOperation;

import javax.swing.*;
import java.util.List;

/**
 * Quick visual test for SwingDiffPanel — launches a JFrame with a diff view.
 * Run with: mvn exec:java -Dexec.mainClass=com.wolterskluwer.wkbe.xmldiff.SwingDiffDemo
 */
public class SwingDiffDemo {
    public static void main(String[] args) throws Exception {
        String oldXml = """
                <catalog>
                    <book id="1">
                        <title>Old Title</title>
                        <price>10.00</price>
                    </book>
                    <book id="2">
                        <title>Remove Me</title>
                    </book>
                </catalog>
                """;
        String newXml = """
                <catalog>
                    <book id="1">
                        <title>New Title</title>
                        <price>12.50</price>
                    </book>
                    <book id="3">
                        <title>Added Book</title>
                    </book>
                </catalog>
                """;

        EventDiffEngine engine = new EventDiffEngine();
        List<EditOperation> ops = engine.diff(oldXml, newXml);

        SwingUtilities.invokeLater(() -> {
            SwingDiffPanel panel = new SwingDiffPanel(ops);
            JFrame frame = panel.showInFrame("XML Diff Demo");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        });
    }
}
