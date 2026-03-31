
# 🏙️ GlobalGAD IA — Intelligent Cadastral Assistant

> AI-powered assistant for municipal cadastral management. Think **Google Maps + ChatGPT for land registry** — ask questions in natural language and visualize results on an interactive map.

Built with **Spring Boot 3.5**, **Spring AI**, and **Ollama** (local LLM — no external API required).

---

## ✨ Features

### 💬 Intelligent Chat
Ask questions about land parcels in plain language and get instant answers:
- *"How many parcels have outstanding debt?"*
- *"Show me all parcels on Calvario street"*
- *"Which owners are missing identification?"*

### 🗺️ Interactive Map
Visualize parcels on a Leaflet-powered map:
- Click any pin to see full parcel details
- GPS-based property location
- Owner info, area, address, and more

### 📋 Data Validation Panel
Automatic data quality report for the cadastral database:
- ❌ 7,463 parcels missing geometry (not visible on map)
- ❌ 876 parcels missing address
- ❌ 417 parcels without registered owner
- ✅ 8,736 active water accounts
- ✅ 4,500 commercial licenses

### ⚡ Performance
- Sub-500ms response times
- 100% local inference via Ollama (no internet dependency)
- Direct database queries — no middleware overhead

---

## 🛠️ Tech Stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.5 |
| AI / LLM | Spring AI, Ollama (local) |
| Database | PostgreSQL + PostGIS |
| Maps | Leaflet.js |
| Build | Maven |

---

## 🚀 Getting Started

### Prerequisites
- Java 21+
- Maven 3.8+
- PostgreSQL with PostGIS extension
- [Ollama](https://ollama.com) running locally

### Run locally

```bash
# 1. Clone the repository
git clone https://github.com/cvillarreal1997/GlobalGadIA.git
cd GlobalGadIA

# 2. Start Ollama with your preferred model
ollama run llama3

# 3. Configure your database connection
cp src/main/resources/application.example.properties \
   src/main/resources/application.properties
# Edit application.properties with your DB credentials

# 4. Run the application
mvn spring-boot:run
```

---

## 🏛️ Use Cases

| Sector | Application |
|---|---|
| Municipality | Cadastral and parcel management |
| Tax collection | Identify properties with outstanding taxes |
| Public services | Water accounts, commercial licenses |
| Audit | Detect and report missing or incomplete data |

---

## 📄 License

MIT License — feel free to use and adapt for your municipality.
