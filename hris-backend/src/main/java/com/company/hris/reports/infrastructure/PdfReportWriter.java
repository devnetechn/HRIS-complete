package com.company.hris.reports.infrastructure;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.company.hris.reports.application.ReportFormat;
import com.company.hris.reports.domain.ReportTable;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.design.JRDesignBand;
import net.sf.jasperreports.engine.design.JRDesignExpression;
import net.sf.jasperreports.engine.design.JRDesignField;
import net.sf.jasperreports.engine.design.JRDesignLine;
import net.sf.jasperreports.engine.design.JRDesignParameter;
import net.sf.jasperreports.engine.design.JRDesignSection;
import net.sf.jasperreports.engine.design.JRDesignStaticText;
import net.sf.jasperreports.engine.design.JRDesignStyle;
import net.sf.jasperreports.engine.design.JRDesignTextField;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.type.HorizontalTextAlignEnum;
import net.sf.jasperreports.engine.type.ModeEnum;
import net.sf.jasperreports.engine.type.TextAdjustEnum;
import net.sf.jasperreports.engine.type.VerticalTextAlignEnum;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.pdf.JRPdfExporter;

/**
 * Writes any report table as a PDF: the layout is built from the columns (relative widths), compiled
 * once per column layout and cached. The header row repeats on every page.
 */
@Component
public class PdfReportWriter {

    private static final Color NAVY = new Color(0x1B, 0x2A, 0x4A);
    private static final Color MUTED = new Color(0x5B, 0x64, 0x72);
    private static final Color RULE = new Color(0xD5, 0xDA, 0xE1);
    private static final Color STRIPE = new Color(0xF5, 0xF7, 0xFA);
    private static final int MARGIN = 28;

    private final Map<String, JasperReport> compiled = new ConcurrentHashMap<>();

    public byte[] write(ReportTable table, String companyName, String generatedText) {
        try {
            int[] widths = widths(table, contentWidth(table), fontSize(table));
            JasperReport report = compiled.computeIfAbsent(layoutKey(table, widths), key -> compile(table, widths));
            Map<String, Object> parameters = new HashMap<>();
            parameters.put("companyName", companyName);
            parameters.put("title", table.title());
            parameters.put("subtitle", table.subtitle().isEmpty() ? null : String.join("\n", table.subtitle()));
            parameters.put("generated", generatedText);
            List<String> notes = new ArrayList<>();
            if (table.rows().isEmpty()) {
                notes.add("No records for the chosen filters.");
            }
            notes.addAll(table.notes());
            parameters.put("notes", notes.isEmpty() ? null : String.join("\n", notes));
            List<String> totals = ReportFormat.totals(table);
            for (int c = 0; c < table.columns().size(); c++) {
                parameters.put("t" + c, totals.isEmpty() ? null : totals.get(c));
            }
            parameters.put("hasTotals", !totals.isEmpty());
            List<Map<String, ?>> rows = new ArrayList<>();
            for (List<String> cells : ReportFormat.rows(table)) {
                Map<String, Object> row = new HashMap<>();
                for (int c = 0; c < cells.size(); c++) {
                    row.put("f" + c, cells.get(c));
                }
                rows.add(row);
            }
            JasperPrint print = JasperFillManager.fillReport(report, parameters, new JRMapCollectionDataSource(rows));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            JRPdfExporter exporter = new JRPdfExporter();
            exporter.setExporterInput(new SimpleExporterInput(print));
            exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
            exporter.exportReport();
            return out.toByteArray();
        } catch (JRException e) {
            throw new IllegalStateException("Could not create the PDF report", e);
        }
    }

    private static int contentWidth(ReportTable table) {
        return (table.isLandscape() ? 842 : 595) - 2 * MARGIN;
    }

    private static float fontSize(ReportTable table) {
        int columns = table.columns().size();
        return columns > 10 ? 6.5f : columns > 7 ? 7.5f : 8.5f;
    }

    private static String layoutKey(ReportTable table, int[] widths) {
        StringBuilder key = new StringBuilder(table.code()).append(table.isLandscape() ? "|L" : "|P")
                .append(java.util.Arrays.toString(widths));
        table.columns().forEach(c -> key.append('|').append(c.header()).append(':').append(c.width())
                .append(':').append(c.numeric()));
        return key.toString();
    }

    private static JasperReport compile(ReportTable table, int[] widths) {
        try {
            return JasperCompileManager.compileReport(design(table, widths));
        } catch (JRException e) {
            throw new IllegalStateException("Could not compile the report layout", e);
        }
    }

    static JasperDesign design(ReportTable table, int[] w) throws JRException {
        int pageWidth = table.isLandscape() ? 842 : 595;
        int pageHeight = table.isLandscape() ? 595 : 842;
        int width = contentWidth(table);
        int columns = table.columns().size();
        float fontSize = fontSize(table);

        JasperDesign d = new JasperDesign();
        d.setName("report_" + Math.abs(layoutKey(table, w).hashCode()));
        d.setPageWidth(pageWidth);
        d.setPageHeight(pageHeight);
        d.setColumnWidth(width);
        d.setLeftMargin(MARGIN);
        d.setRightMargin(MARGIN);
        d.setTopMargin(24);
        d.setBottomMargin(24);
        JRDesignStyle base = new JRDesignStyle();
        base.setName("Base");
        base.setDefault(true);
        base.setFontName("DejaVu Sans");
        base.setFontSize(fontSize);
        base.setForecolor(new Color(0x1F, 0x29, 0x37));
        d.addStyle(base);
        for (String name : new String[] {"companyName", "title", "subtitle", "generated", "notes"}) {
            parameter(d, name, String.class);
        }
        parameter(d, "hasTotals", Boolean.class);
        for (int c = 0; c < columns; c++) {
            parameter(d, "t" + c, String.class);
            JRDesignField field = new JRDesignField();
            field.setName("f" + c);
            field.setValueClass(String.class);
            d.addField(field);
        }

        int[] x = new int[columns];
        int position = 0;
        for (int c = 0; c < columns; c++) {
            x[c] = position;
            position += w[c];
        }

        JRDesignBand title = new JRDesignBand();
        title.setHeight(62);
        title.addElement(text("$P{companyName}", 0, 0, width, 14, 10, true, NAVY, HorizontalTextAlignEnum.LEFT, false));
        title.addElement(text("$P{title}", 0, 15, width, 18, 13, true, NAVY, HorizontalTextAlignEnum.LEFT, false));
        JRDesignTextField subtitle = text("$P{subtitle}", 0, 34, width, 12, 8, false, MUTED,
                HorizontalTextAlignEnum.LEFT, true);
        title.addElement(subtitle);
        JRDesignTextField generated = text("$P{generated}", 0, 46, width, 12, 7, false, MUTED,
                HorizontalTextAlignEnum.LEFT, false);
        generated.setPositionType(net.sf.jasperreports.engine.type.PositionTypeEnum.FLOAT);
        title.addElement(generated);
        d.setTitle(title);

        JRDesignBand header = new JRDesignBand();
        header.setHeight(18);
        for (int c = 0; c < columns; c++) {
            ReportTable.Column column = table.columns().get(c);
            JRDesignStaticText cell = new JRDesignStaticText();
            cell.setX(x[c]);
            cell.setY(0);
            cell.setWidth(w[c]);
            cell.setHeight(18);
            cell.setText(column.header());
            cell.setBold(true);
            cell.setForecolor(Color.WHITE);
            cell.setMode(ModeEnum.OPAQUE);
            cell.setBackcolor(NAVY);
            cell.setHorizontalTextAlign(column.numeric() ? HorizontalTextAlignEnum.RIGHT : HorizontalTextAlignEnum.LEFT);
            cell.setVerticalTextAlign(VerticalTextAlignEnum.MIDDLE);
            cell.getLineBox().setLeftPadding(3);
            cell.getLineBox().setRightPadding(3);
            header.addElement(cell);
        }
        d.setColumnHeader(header);

        JRDesignBand detail = new JRDesignBand();
        detail.setHeight(14);
        for (int c = 0; c < columns; c++) {
            JRDesignTextField cell = text("$F{f" + c + "}", x[c], 0, w[c], 14, fontSize, false, null,
                    table.columns().get(c).numeric() ? HorizontalTextAlignEnum.RIGHT : HorizontalTextAlignEnum.LEFT, true);
            cell.setMode(ModeEnum.OPAQUE);
            cell.setBackcolor(Color.WHITE);
            cell.getLineBox().setLeftPadding(3);
            cell.getLineBox().setRightPadding(3);
            cell.getLineBox().getBottomPen().setLineWidth(0.5f);
            cell.getLineBox().getBottomPen().setLineColor(RULE);
            cell.setStretchType(net.sf.jasperreports.engine.type.StretchTypeEnum.CONTAINER_HEIGHT);
            detail.addElement(cell);
        }
        ((JRDesignSection) d.getDetailSection()).addBand(detail);

        JRDesignBand summary = new JRDesignBand();
        summary.setHeight(40);
        JRDesignBand totalsHolder = summary;
        for (int c = 0; c < columns; c++) {
            JRDesignTextField cell = text("$P{t" + c + "}", x[c], 0, w[c], 16, fontSize, true, null,
                    table.columns().get(c).numeric() ? HorizontalTextAlignEnum.RIGHT : HorizontalTextAlignEnum.LEFT, false);
            cell.getLineBox().setLeftPadding(3);
            cell.getLineBox().setRightPadding(3);
            cell.getLineBox().getTopPen().setLineWidth(1f);
            cell.getLineBox().getTopPen().setLineColor(NAVY);
            cell.setPrintWhenExpression(new JRDesignExpression("$P{hasTotals}"));
            totalsHolder.addElement(cell);
        }
        JRDesignTextField notes = text("$P{notes}", 0, 22, width, 12, 7.5f, false, MUTED, HorizontalTextAlignEnum.LEFT, true);
        notes.setPositionType(net.sf.jasperreports.engine.type.PositionTypeEnum.FLOAT);
        summary.addElement(notes);
        d.setSummary(summary);

        JRDesignBand footer = new JRDesignBand();
        footer.setHeight(16);
        JRDesignLine rule = new JRDesignLine();
        rule.setX(0);
        rule.setY(2);
        rule.setWidth(width);
        rule.setHeight(0);
        rule.setForecolor(RULE);
        footer.addElement(rule);
        footer.addElement(text("$P{title}", 0, 4, width - 80, 12, 7, false, MUTED, HorizontalTextAlignEnum.LEFT, false));
        footer.addElement(text("\"Page \" + $V{PAGE_NUMBER}", width - 80, 4, 80, 12, 7, false, MUTED,
                HorizontalTextAlignEnum.RIGHT, false));
        d.setPageFooter(footer);

        d.setWhenNoDataType(net.sf.jasperreports.engine.type.WhenNoDataTypeEnum.ALL_SECTIONS_NO_DETAIL);
        return d;
    }

    /** Values up to this many characters (dates, times, amounts) are never wrapped. */
    static final int SHORT_VALUE = 16;

    /**
     * Column widths in points. Each column is at least as wide as the longest word of its header (bold
     * text, so headers wrap between words, never inside one) and its longest short value. The rest of
     * the width is shared by weight; longer text such as names may wrap.
     */
    public static int[] widths(ReportTable table, int width, float fontSize) {
        int columns = table.columns().size();
        double charWidth = fontSize * 0.62;
        int[] min = new int[columns];
        int minTotal = 0;
        int weightTotal = 0;
        for (int c = 0; c < columns; c++) {
            int longest = 0;
            for (String word : table.columns().get(c).header().split("\\s+")) {
                longest = Math.max(longest, word.length());
            }
            int value = 0;
            ReportTable.Kind kind = table.columns().get(c).kind();
            for (java.util.List<Object> row : table.rows()) {
                int length = ReportFormat.format(kind, row.get(c)).length();
                if (length <= SHORT_VALUE) {
                    value = Math.max(value, length);
                }
            }
            if (table.hasTotals()) {
                Object total = table.totals().get(c);
                value = Math.max(value, total == null ? 5 : ReportFormat.format(kind, total).length() + 1);
            }
            min[c] = (int) Math.ceil(Math.max(longest * charWidth, value * fontSize * 0.56)) + 8;
            minTotal += min[c];
            weightTotal += table.columns().get(c).width();
        }
        int[] w = new int[columns];
        int spare = Math.max(0, width - minTotal);
        int used = 0;
        for (int c = 0; c < columns; c++) {
            if (minTotal > width) {
                w[c] = (int) Math.floor((double) min[c] * width / minTotal);
            } else {
                w[c] = min[c] + (int) Math.floor((double) spare * table.columns().get(c).width() / weightTotal);
            }
            used += w[c];
        }
        w[columns - 1] += width - used;
        return w;
    }

    private static void parameter(JasperDesign d, String name, Class<?> type) throws JRException {
        JRDesignParameter p = new JRDesignParameter();
        p.setName(name);
        p.setValueClass(type);
        d.addParameter(p);
    }

    private static JRDesignTextField text(String expression, int x, int y, int w, int h, float size, boolean bold,
                                          Color color, HorizontalTextAlignEnum align, boolean stretch) {
        JRDesignTextField t = new JRDesignTextField();
        t.setX(x);
        t.setY(y);
        t.setWidth(w);
        t.setHeight(h);
        t.setExpression(new JRDesignExpression(expression));
        t.setFontSize(size);
        t.setBold(bold);
        t.setBlankWhenNull(true);
        if (color != null) {
            t.setForecolor(color);
        }
        t.setHorizontalTextAlign(align);
        t.setVerticalTextAlign(VerticalTextAlignEnum.MIDDLE);
        if (stretch) {
            t.setTextAdjust(TextAdjustEnum.STRETCH_HEIGHT);
        }
        return t;
    }
}
