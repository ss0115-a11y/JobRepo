# Distributed Job Scheduler

## Architecture Overview
A high-concurrency, distributed job scheduling system utilizing a polling-based engine for reliable task execution.

### Key Technical Decisions
* **Database Strategy:** Built on PostgreSQL with `SKIP LOCKED` semantics. This ensures multiple worker nodes can compete for jobs from the same queue without deadlocks or duplicate processing.
* **Concurrency Engine:** Java 21-based `WorkerEngine` utilizing virtual threads to manage high throughput with minimal memory overhead.
* **Real-time Observability:** Custom Next.js dashboard featuring WebSocket-based live streaming of system health, worker status, and queue depth.
* **Data Integrity:** Schema management handled via Flyway migrations to ensure environment consistency.

## Tech Stack
* **Backend:** Java, Spring Boot, Spring JDBC
* **Frontend:** Next.js, Tailwind CSS, WebSockets
* **Database:** PostgreSQL (Neon Cloud)

## Setup Instructions
1. Configure `application.yml` with your database connection string.
2. Build the project: `mvn clean install`
3. Launch: `mvn spring-boot:run`
4. Start dashboard: `npm run dev`
