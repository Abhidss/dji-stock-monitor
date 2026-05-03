package org.example;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.XYPlot;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;
import yahoofinance.YahooFinance;
import yahoofinance.Stock;

import javax.swing.*;
import java.awt.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class App extends JFrame {
    
    private static final ConcurrentLinkedQueue<StockEntry> stockQueue = new ConcurrentLinkedQueue<>();
    private XYSeries series;
    private JLabel currentPriceLabel;
    private JLabel queueSizeLabel;
    private JLabel statusLabel;
    private JLabel errorCountLabel;
    
    private static final DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    
    private int dataPointCounter = 0;
    private final AtomicInteger requestCount = new AtomicInteger(0);
    private final AtomicInteger successCount = new AtomicInteger(0);
    private final AtomicInteger errorCount = new AtomicInteger(0);
    private int consecutiveErrors = 0;
    
    // Multiple API endpoints for redundancy
    private final String[] API_ENDPOINTS = {
        "https://query1.finance.yahoo.com/v8/finance/chart/%5EDJI",
        "https://query2.finance.yahoo.com/v8/finance/chart/%5EDJI",
        "https://query1.finance.yahoo.com/v6/finance/quote?symbols=^DJI",
        "https://query2.finance.yahoo.com/v6/finance/quote?symbols=^DJI"
    };
    
    private int currentEndpoint = 0;
    
    public App() {
        initUI();
        startDataCollection();
    }
    
    private void initUI() {
        setTitle("Dow Jones Industrial Average - Live Stock Monitor | Citi Risk Management");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(10, 10));
        setSize(1000, 600);
        setLocationRelativeTo(null);
        
        // Create chart
        series = new XYSeries("DJIA Price");
        XYSeriesCollection dataset = new XYSeriesCollection(series);
        JFreeChart chart = ChartFactory.createXYLineChart(
            "Dow Jones Industrial Average - Real-Time Price Movement",
            "Data Points (Most Recent 50)",
            "Stock Price (USD)",
            dataset
        );
        
        // Customize chart
        chart.setBackgroundPaint(new Color(30, 30, 45));
        chart.getTitle().setPaint(Color.WHITE);
        XYPlot plot = chart.getXYPlot();
        plot.setBackgroundPaint(new Color(45, 45, 60));
        plot.getRenderer().setSeriesPaint(0, Color.GREEN);
        
        ChartPanel chartPanel = new ChartPanel(chart);
        
        // Create info panel
        JPanel infoPanel = createInfoPanel();
        JPanel statusBar = createStatusBar();
        
        add(chartPanel, BorderLayout.CENTER);
        add(infoPanel, BorderLayout.EAST);
        add(statusBar, BorderLayout.SOUTH);
    }
    
    private JPanel createInfoPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        panel.setBackground(new Color(45, 45, 60));
        panel.setPreferredSize(new Dimension(280, 0));
        
        JLabel titleLabel = new JLabel("DJIA MONITOR");
        titleLabel.setFont(new Font("Arial", Font.BOLD, 18));
        titleLabel.setForeground(new Color(255, 100, 100));
        titleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        
        statusLabel = new JLabel("● CONNECTING");
        statusLabel.setFont(new Font("Arial", Font.PLAIN, 12));
        statusLabel.setForeground(Color.YELLOW);
        statusLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        
        // Current Price
        JPanel pricePanel = new JPanel();
        pricePanel.setBorder(BorderFactory.createTitledBorder("CURRENT PRICE"));
        pricePanel.setBackground(new Color(45, 45, 60));
        currentPriceLabel = new JLabel("--");
        currentPriceLabel.setFont(new Font("Arial", Font.BOLD, 36));
        currentPriceLabel.setForeground(Color.GREEN);
        pricePanel.add(currentPriceLabel);
        
        // Queue Status
        JPanel queuePanel = new JPanel();
        queuePanel.setBorder(BorderFactory.createTitledBorder("QUEUE STATUS"));
        queuePanel.setBackground(new Color(45, 45, 60));
        queuePanel.setLayout(new GridLayout(2, 1));
        queueSizeLabel = new JLabel("Stored: 0");
        queueSizeLabel.setForeground(Color.WHITE);
        JLabel pointsLabel = new JLabel("Points: 0");
        pointsLabel.setForeground(Color.WHITE);
        queuePanel.add(queueSizeLabel);
        queuePanel.add(pointsLabel);
        
        // Error Stats
        JPanel errorPanel = new JPanel();
        errorPanel.setBorder(BorderFactory.createTitledBorder("ERRORS"));
        errorPanel.setBackground(new Color(45, 45, 60));
        errorCountLabel = new JLabel("Rate Limits: 0");
        errorCountLabel.setForeground(Color.RED);
        errorPanel.add(errorCountLabel);
        
        new Timer(1000, e -> {
            pointsLabel.setText("Points: " + dataPointCounter);
            queueSizeLabel.setText("Stored: " + stockQueue.size());
            errorCountLabel.setText("Errors: " + errorCount.get());
        }).start();
        
        panel.add(titleLabel);
        panel.add(Box.createRigidArea(new Dimension(0, 10)));
        panel.add(statusLabel);
        panel.add(Box.createRigidArea(new Dimension(0, 20)));
        panel.add(pricePanel);
        panel.add(Box.createRigidArea(new Dimension(0, 15)));
        panel.add(queuePanel);
        panel.add(Box.createRigidArea(new Dimension(0, 15)));
        panel.add(errorPanel);
        
        return panel;
    }
    
    private JPanel createStatusBar() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        panel.setBackground(new Color(30, 30, 45));
        JLabel statusBarLabel = new JLabel("Attempting to fetch data from Yahoo Finance...");
        statusBarLabel.setForeground(Color.LIGHT_GRAY);
        panel.add(statusBarLabel);
        
        // Update status bar periodically
        new Timer(500, e -> {
            if (successCount.get() > 0) {
                statusBarLabel.setText("Last successful update: " + 
                    LocalDateTime.now().format(timeFormatter) + 
                    " | Success rate: " + 
                    String.format("%.0f%%", (successCount.get() * 100.0) / Math.max(1, requestCount.get())));
            }
        }).start();
        
        return panel;
    }
    
    private void startDataCollection() {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(1);
        
        // Try every 5 seconds with fallback strategies
        executor.scheduleAtFixedRate(() -> {
            boolean success = queryWithFallback();
            
            if (!success) {
                consecutiveErrors++;
                if (consecutiveErrors > 10) {
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("⚠ BLOCKED - Try VPN");
                        statusLabel.setForeground(Color.RED);
                    });
                }
            } else {
                consecutiveErrors = 0;
            }
        }, 0, 5, TimeUnit.SECONDS);
        
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n" + "=".repeat(60));
            System.out.println("FINAL STATISTICS");
            System.out.println("=".repeat(60));
            System.out.println("Total requests: " + requestCount.get());
            System.out.println("Successful: " + successCount.get());
            System.out.println("Errors (429 rate limits): " + errorCount.get());
            System.out.println("Final queue size: " + stockQueue.size());
            System.out.println("\nALL STORED VALUES (Price + Timestamp):");
            System.out.println("-".repeat(60));
            int idx = 1;
            for (StockEntry entry : stockQueue) {
                System.out.printf("%d. %s - $%.2f%n", 
                    idx++, entry.timestamp.format(dateFormatter), entry.price);
            }
            executor.shutdown();
        }));
    }
    
    private boolean queryWithFallback() {
        // Try multiple endpoints
        for (int attempt = 0; attempt < API_ENDPOINTS.length; attempt++) {
            try {
                String price = fetchPriceFromEndpoint(API_ENDPOINTS[currentEndpoint]);
                if (price != null) {
                    processPriceData(new BigDecimal(price));
                    return true;
                }
            } catch (Exception e) {
                // Try next endpoint
                currentEndpoint = (currentEndpoint + 1) % API_ENDPOINTS.length;
            }
        }
        
        // If all endpoints fail, try the YahooFinance library as last resort
        try {
            Stock stock = YahooFinance.get("^DJI");
            BigDecimal price = stock.getQuote().getPrice();
            if (price != null && price.compareTo(BigDecimal.ZERO) > 0) {
                processPriceData(price);
                return true;
            }
        } catch (Exception e) {
            errorCount.incrementAndGet();
            SwingUtilities.invokeLater(() -> {
                statusLabel.setText("⚠ RATE LIMITED");
                statusLabel.setForeground(Color.RED);
            });
        }
        
        return false;
    }
    
    private String fetchPriceFromEndpoint(String urlString) {
        try {
            URL url = new URL(urlString);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            
            // Rotate user agents
            String[] userAgents = {
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/120.0.0.0",
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120.0.0.0"
            };
            
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", userAgents[requestCount.get() % userAgents.length]);
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            conn.setRequestProperty("Origin", "https://finance.yahoo.com");
            conn.setRequestProperty("Referer", "https://finance.yahoo.com/");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            
            int responseCode = conn.getResponseCode();
            
            if (responseCode == 200) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
                reader.close();
                
                return extractPriceFromJson(response.toString());
            } else if (responseCode == 429) {
                errorCount.incrementAndGet();
                return null;
            }
        } catch (Exception e) {
            // Silently fail
        }
        return null;
    }
    
    private String extractPriceFromJson(String json) {
        try {
            // Try v8/chart endpoint format
            if (json.contains("regularMarketPrice")) {
                int idx = json.indexOf("regularMarketPrice");
                idx = json.indexOf(":", idx);
                int endIdx = json.indexOf(",", idx);
                if (endIdx == -1) endIdx = json.indexOf("}", idx);
                return json.substring(idx + 1, endIdx).trim();
            }
            // Try quote endpoint format
            if (json.contains("regularMarketPrice")) {
                int idx = json.indexOf("regularMarketPrice");
                idx = json.indexOf(":", idx);
                int endIdx = json.indexOf(",", idx);
                return json.substring(idx + 1, endIdx).trim();
            }
        } catch (Exception e) {
            // Parse error
        }
        return null;
    }
    
    private void processPriceData(BigDecimal price) {
        LocalDateTime now = LocalDateTime.now();
        requestCount.incrementAndGet();
        successCount.incrementAndGet();
        
        StockEntry entry = new StockEntry(price, now);
        stockQueue.offer(entry);
        
        SwingUtilities.invokeLater(() -> {
            dataPointCounter++;
            series.add(dataPointCounter, price.doubleValue());
            if (series.getItemCount() > 50) {
                series.remove(0);
            }
            currentPriceLabel.setText(String.format("$%.2f", price));
            statusLabel.setText("● ACTIVE");
            statusLabel.setForeground(Color.GREEN);
        });
        
        System.out.println("[" + now.format(timeFormatter) + 
                         "] ✓ $" + price.setScale(2, RoundingMode.HALF_UP) + 
                         " | Queue: " + stockQueue.size());
    }
    
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {}
        
        SwingUtilities.invokeLater(() -> new App().setVisible(true));
    }
    
    static class StockEntry {
        BigDecimal price;
        LocalDateTime timestamp;
        
        StockEntry(BigDecimal price, LocalDateTime timestamp) {
            this.price = price;
            this.timestamp = timestamp;
        }
        
        BigDecimal getPrice() { return price; }
        LocalDateTime getTimestamp() { return timestamp; }
    }
}