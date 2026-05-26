# ExamNexus - Personal AI Study Assistant

A production-ready Retrieval-Augmented Generation (RAG) backend API built with Java 17, Spring Boot 3.x, Spring AI, and PostgreSQL with pgvector extension.

## Features

- **PDF Document Ingestion**: Upload and process PDF study materials
- **Intelligent Chunking**: Automatic text splitting using token-based segmentation
- **Vector Embeddings**: Store document chunks as embeddings in PostgreSQL with pgvector
- **RAG-powered Chat**: Query your documents using LLM with context-aware responses
- **REST API**: Clean RESTful endpoints for document management and chat

## Tech Stack

- **Backend**: Java 17, Spring Boot 3.3.0
- **AI Orchestration**: Spring AI 1.0.0-M4
- **Database**: PostgreSQL 16 with pgvector extension
- **Build Tool**: Maven
- **Infrastructure**: Docker Compose
- **LLM**: OpenAI GPT-4o (configurable)

## Prerequisites

- Java 17 or higher
- Maven 3.8+
- Docker and Docker Compose
- OpenAI API Key

## Quick Start

### 1. Clone the Repository

```bash
git clone <repository-url>
cd ExamNexus
```

### 2. Configure OpenAI API Key

Set your OpenAI API key as an environment variable:

```bash
# On Linux/Mac
export OPENAI_API_KEY=your-openai-api-key-here

# On Windows (PowerShell)
$env:OPENAI_API_KEY="your-openai-api-key-here"

# Or update application.yml directly
```

### 3. Start PostgreSQL with Docker Compose

```bash
docker-compose up -d
```

This will start PostgreSQL 16 with pgvector extension on port 5432.

### 4. Build and Run the Application

```bash
mvn clean install
mvn spring-boot:run
```

The application will start on `http://localhost:8080`

## API Endpoints

### Upload Document

**POST** `/api/documents/upload`

Upload a PDF file for ingestion into the vector store.

**Request:**
- Content-Type: `multipart/form-data`
- Body: `file` (PDF file)

**Response:**
```json
{
  "message": "Document uploaded successfully",
  "details": "Successfully ingested PDF 'study.pdf' into 42 chunks"
}
```

**Example using curl:**
```bash
curl -X POST http://localhost:8080/api/documents/upload \
  -F "file=@study.pdf"
```

### Chat with Documents

**POST** `/api/chat`

Ask questions about your uploaded documents.

**Request:**
```json
{
  "question": "What are the key concepts in Chapter 3?",
  "context": "" // Optional additional context
}
```

**Response:**
```json
{
  "answer": "Based on the study materials, Chapter 3 covers...",
  "question": "What are the key concepts in Chapter 3?"
}
```

**Example using curl:**
```bash
curl -X POST http://localhost:8080/api/chat \
  -H "Content-Type: application/json" \
  -d '{"question": "Explain the main topics"}'
```

### Clear All Documents

**DELETE** `/api/documents/clear`

Remove all documents from the vector store.

**Response:**
```json
{
  "message": "All documents cleared successfully"
}
```

### Health Check

**GET** `/api/health`

Check if the API is running.

**Response:**
```json
{
  "status": "UP",
  "service": "ExamNexus API"
}
```

## Configuration

### Database Configuration

The database configuration is in `docker-compose.yml` and `application.yml`:

- **Host**: localhost:5432
- **Database**: examnexus
- **Username**: examnexus
- **Password**: examnexus123

### Vector Store Configuration

- **Dimension**: 1536 (OpenAI embeddings)
- **Index Type**: ivfflat
- **Distance Type**: cosine
- **Top K**: 3 (retrieved chunks per query)
- **Similarity Threshold**: 0.75

### Text Splitting Configuration

- **Chunk Size**: 1000 tokens
- **Overlap**: 200 tokens
- **Minimum Chunk Size**: 5 tokens
- **Maximum Chunk Size**: 5000 tokens

## Project Structure

```
ExamNexus/
├── src/
│   └── main/
│       ├── java/
│       │   └── com/
│       │       └── examnexus/
│       │           ├── ExamNexusApplication.java
│       │           ├── config/
│       │           │   └── SpringAiConfig.java
│       │           ├── controller/
│       │           │   └── StudyController.java
│       │           └── service/
│       │               ├── DocumentIngestionService.java
│       │               └── StudyChatService.java
│       └── resources/
│           └── application.yml
├── docker-compose.yml
├── pom.xml
└── README.md
```

## Development

### Running Tests

```bash
mvn test
```

### Building for Production

```bash
mvn clean package
java -jar target/examnexus-1.0.0.jar
```

### Stopping Docker Compose

```bash
docker-compose down
```

To remove volumes (clears database data):

```bash
docker-compose down -v
```

## Troubleshooting

### Database Connection Issues

Ensure PostgreSQL is running:
```bash
docker-compose ps
```

Check logs:
```bash
docker-compose logs postgres
```

### OpenAI API Errors

Verify your API key is set correctly:
```bash
echo $OPENAI_API_KEY
```

### PDF Upload Fails

Ensure the file is a valid PDF and under 50MB (configured in application.yml).

## License

This project is provided as-is for educational and personal use.

## Support

For issues and questions, please refer to the project documentation or create an issue in the repository.
