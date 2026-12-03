# Smart Job Application Tracker with Interview Prep

> IT314 Software Engineering Project (Group 3)
> A web app that helps students track job applications, record interview rounds and debriefs, practice weak topics, and view placement analytics in one place.

**Live URL:** https://smart-job-application-tracker-with.vercel.app/

---

## Why We Built It

Managing multiple job and internship applications in spreadsheets and scattered notes gets messy fast, leading to three common problems:

- Applications go quiet and nobody notices until it is too late to follow up.
- What you were asked in an interview is mostly forgotten in a day or two.
- Preparation follows a generic question list instead of the topics you are actually weak in.

---

## What It Does

- **Application Tracking:** Add, edit, search, and filter job applications using both a List view and a drag-and-drop Kanban board. Stages follow fixed state transitions with full status history, and applications that stay quiet too long get flagged as stalled.
- **Resumes, Contacts, Companies and Offers:** Upload PDF or DOCX resumes (checked by file size, extension, MIME type, and file signature), clone or download versions, track company notes and contacts, and compare job offers side by side.
- **Interview Debriefs and Question Bank:** Record interview rounds and quick 3-minute debriefs right after an interview, save asked questions into a 288-question bank across 48 topics, maintain STAR stories, and browse or share company interview experiences in the Company Directory.
- **Prep, Mock Interviews and Goals:** Track topic mastery that decays when you stop practicing, use a daily review queue, take timed mock interviews (3 to 10 questions), view topic recommendations, and monitor weekly goals on a 52-week activity heatmap.
- **Analytics and Reports:** View application funnels and conversion rates (with warnings when sample size is under 5), and download formatted PDF or CSV reports.
- **Account Security and Privacy:** Uses Argon2id password hashing, JWT login and refresh tokens, optional OAuth sign-in, per-user ownership isolation (returning 404 for other users' records), full JSON backup, account deletion, Light/Dark themes, and opt-in Privacy and Federated Learning Ledger settings (backed by the local Docker ML service).

---

## Tech Stack

| Part | Tools Used |
|---|---|
| Frontend (`frontend/`) | React 19, TypeScript, Vite 8, Tailwind CSS, TanStack React Query, Recharts |
| Backend (`api/`) | Java 21, Spring Boot 3.5.3, Spring Security (JWT + Argon2id), PostgreSQL 16, Flyway, OpenPDF |
| ML Service (`fl-service/`) | Python 3.11+, FastAPI, Flower (`flwr`), NumPy, scikit-learn |
| Testing | JUnit 5, Mockito, Testcontainers, JaCoCo 0.8.15, Vitest 5.0.1, axe-core, Pytest, coverage.py 7.18.0 |
| Hosting and DevOps | Docker, Docker Compose, GitHub Actions CI, Vercel (Frontend), Render (Backend + PostgreSQL) |

---

## How to Run Locally

### 1. Requirements
- Docker and Docker Compose
- Java 21+ and Maven (for backend tests)
- Node.js 20+ and npm (for frontend)
- Python 3.11+ (for the ML service)

### 2. Start Database and Backend
```bash
cp .env.example .env
docker compose up -d
```
If you also want to run the local Federated Learning service (`fl-service` on port 8000):
```bash
docker compose -f docker-compose.yml -f docker-compose.fl.yml up -d
```

### 3. Start Frontend
```bash
cd frontend
npm ci
npm run dev
```
Open `http://localhost:5173` in your browser.

---

## Running Tests and Coverage

- **Backend (`api/`):** `cd api && mvn clean verify` (JUnit 5 + Mockito + Testcontainers + JaCoCo)
- **Frontend (`frontend/`):** `cd frontend && npx vitest run --coverage` (Vitest + React Testing Library + V8 coverage)
- **ML Service (`fl-service/`):** `cd fl-service && pytest --cov=app --cov-branch` (Pytest + coverage.py)

---

## Team (IT314, Group 3)

- **Group Leader:** Anuj Madhani (`202401017`)
- **Backend:** Anuj Madhani (`202401017`), Harshit Goyal (`202401065`), Achintya Chandwani (`202401035`), Dev Bhavsar (`202401031`)
- **Frontend:** Anshul Rai (`202401016`), Abhishek Rathore (`202401007`), Chinmay Dak (`202401039`)
- **AI/ML:** Aaditya Kaushik (`202401001`), Nirmal Nakum (`202401022`), Ved Dhanani (`202401048`)
