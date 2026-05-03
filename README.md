# City Complaints Spring Boot

Spring Boot 3.2+ reimplementation of the FastAPI multi-tenant complaint system.

## Quick Start

```bash
# Prerequisites: Java 21, Maven 3.8+, Docker Desktop

# Build
mvn clean package

# Start all services
docker compose up --build

# Check API is up
curl http://localhost:8000/actuator/health
```

## Architecture

- **API**: Spring Boot 3.2+ with virtual threads (Java 21)
- **Database**: PostgreSQL 16 + PostGIS + pgvector (Row-Level Security)
- **Cache**: Redis 7 (H3 geo-cache)
- **Embeddings**: DJL with HuggingFace `all-MiniLM-L6-v2`
- **Async**: Spring Data R2DBC (non-blocking)

## Implementation Phases

1. ✅ Phase 1: Project Foundation & Configuration
2. ⏳ Phase 2: Database Layer & RLS Security
3. ⏳ Phase 3: Authentication & Tenant Management
4. ⏳ Phase 4: Embedding Service with DJL
5. ⏳ Phase 5: Complaint Submission & Grouping Pipeline
6. ⏳ Phase 6: Group Management Endpoints
7. ⏳ Phase 7: Observability & Monitoring
8. ⏳ Phase 8: Docker & Deployment

## Configuration

All settings via environment variables (see `.env` and `application.yml`).

### Key Settings

```
DATABASE_HOST=postgres
REDIS_HOST=redis
JWT_SECRET=change-me-in-production-use-256-bit-random-string
ADMIN_SECRET=admin-secret-change-in-production
GEO_RADIUS_METERS=200.0
H3_RESOLUTION=10
GROUPING_WINDOW_DAYS=30
COSINE_THRESHOLD_AUTO=0.80
COSINE_THRESHOLD_REVIEW=0.70
```

## API Reference

See original Python repo documentation. All endpoints are identical.

- `POST /tenants` — Create tenant
- `POST /auth/token` — Get JWT token
- `POST /complaints` — Submit complaint
- `GET /complaints/{id}` — Get complaint
- `GET /complaint-groups` — List groups
- `GET /complaint-groups/{id}` — Get group detail
- `PATCH /complaint-groups/{id}/status` — Update group status

## Development

### Rebuild after code changes

```bash
mvn clean package
docker compose up --build
```

### View logs

```bash
docker compose logs -f api
```

### Access database

```bash
psql -h localhost -U appuser -d citycomplaints
```

### Redis CLI

```bash
redis-cli -h localhost
```

## Testing

```bash
# Create tenant
curl -X POST http://localhost:8000/tenants \
  -H "X-Admin-Secret: admin-secret-change-in-production" \
  -H "Content-Type: application/json" \
  -d '{"city": "New York City", "department": "Roads & Infrastructure"}' | jq .

# Get token
TOKEN=$(curl -s "http://localhost:8000/auth/token?city=New+York+City&department=Roads+%26+Infrastructure" | jq -r .access_token)

# Submit complaint
curl -X POST http://localhost:8000/complaints \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "category": "pothole",
    "title": "Large pothole on Main Street",
    "description": "There is a large pothole on Main Street that needs immediate repair.",
    "latitude": 40.7580,
    "longitude": -73.9855,
    "address": "Main Street, NY 10001"
  }' | jq .
```

## Observability

- **Health**: `GET /actuator/health`
- **Metrics**: `GET /actuator/prometheus` (Prometheus format)
- **Logs**: Structured JSON to stdout (Spring Cloud Sleuth trace IDs)

## References

- [Spring Boot Documentation](https://spring.io/projects/spring-boot)
- [Spring Data R2DBC](https://spring.io/projects/spring-data-r2dbc)
- [Spring Data Redis](https://spring.io/projects/spring-data-redis)
- [Deep Java Library (DJL)](https://docs.djl.ai/)
- [Uber H3](https://h3geo.org/)
