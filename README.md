cat > README.md << 'EOF'
# DJIA Real-Time Stock Monitor

## Overview
This application monitors the Dow Jones Industrial Average (DJIA) in real-time for Citi risk management.

## Features
- ✅ Queries stock price every 5 seconds
- ✅ Stores each price + timestamp in a queue
- ✅ Displays live updating line graph
- ✅ Professional dashboard with color-coded price changes
- ✅ Real-time risk monitoring

## Technologies
- Java 11+
- Swing (UI Framework)
- JFreeChart (Graphing)
- Yahoo Finance API

## Setup & Run
```bash
gradle clean build -x test
gradle run
