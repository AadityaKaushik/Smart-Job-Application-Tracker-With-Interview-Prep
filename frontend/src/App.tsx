import { Route, Routes } from 'react-router-dom'
import { LoginPage } from '@/pages/LoginPage'
import { NotFoundPage } from '@/pages/NotFoundPage'
import { RegisterPage } from '@/pages/RegisterPage'
import { ProtectedRoute } from '@/components/auth/ProtectedRoute'
import { AppShell } from '@/components/layout/AppShell'
import { DashboardPage } from '@/pages/dashboard/DashboardPage'
import { ApplicationsListPage } from '@/pages/applications/ApplicationsListPage'
import { ApplicationsBoardPage } from '@/pages/applications/ApplicationsBoardPage'
import { ApplicationDetailPage } from '@/pages/applications/ApplicationDetailPage'
import { ApplicationFormPage } from '@/pages/applications/ApplicationFormPage'
import { ResumesListPage } from '@/pages/resumes/ResumesListPage'
import { ResumeDetailPage } from '@/pages/resumes/ResumeDetailPage'
import { ResumeFormPage } from '@/pages/resumes/ResumeFormPage'
import { InterviewsListPage } from '@/pages/interviews/InterviewsListPage'
import { InterviewDetailPage } from '@/pages/interviews/InterviewDetailPage'
import { InterviewFormPage } from '@/pages/interviews/InterviewFormPage'
import { InterviewDebriefPage } from '@/pages/interviews/InterviewDebriefPage'
import { AnalyticsPage } from '@/pages/analytics/AnalyticsPage'
import { RecommendationsPage } from '@/pages/recommendations/RecommendationsPage'
import { NotificationsPage } from '@/pages/notifications/NotificationsPage'
import { PrepPage } from '@/pages/prep/PrepPage'
import { QuestionBankPage } from '@/pages/prep/QuestionBankPage'
import { MockInterviewPage } from '@/pages/prep/MockInterviewPage'
import { PrivacyPage } from '@/pages/privacy/PrivacyPage'
import { PrivacyPolicyPage } from '@/pages/privacy/PrivacyPolicyPage'
import { HelpPage } from '@/pages/help/HelpPage'
import { ContactsPage } from '@/pages/contacts/ContactsPage'
import { CompaniesPage } from '@/pages/companies/CompaniesPage'
import { CompanyDetailPage } from '@/pages/companies/CompanyDetailPage'
import { OffersPage } from '@/pages/offers/OffersPage'
import { GoalsPage } from '@/pages/goals/GoalsPage'
import { DirectoryPage } from '@/pages/directory/DirectoryPage'
import { DirectoryProfilePage } from '@/pages/directory/DirectoryProfilePage'
import { LandingPage } from '@/pages/landing/LandingPage'
import { StoriesListPage } from '@/pages/stories/StoriesListPage'
import { StoryDetailPage } from '@/pages/stories/StoryDetailPage'
import { StoryFormPage } from '@/pages/stories/StoryFormPage'
import { ForgotPasswordPage } from '@/pages/auth/ForgotPasswordPage'
import { ResetPasswordPage } from '@/pages/auth/ResetPasswordPage'
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage'
import { OAuthCallbackPage } from '@/pages/auth/OAuthCallbackPage'
import { FederatedLearningDemoPage } from '@/pages/privacy/FederatedLearningDemoPage'
import { AccountPage } from '@/pages/account/AccountPage'

function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />
      <Route path="/verify-email" element={<VerifyEmailPage />} />
      <Route path="/oauth/callback" element={<OAuthCallbackPage />} />
      <Route path="/privacy-policy" element={<PrivacyPolicyPage />} />
      <Route path="/help" element={<HelpPage />} />
      <Route element={<ProtectedRoute signedOutHome={<LandingPage />} />}>
        <Route element={<AppShell />}>
          <Route index element={<DashboardPage />} />
          <Route path="/applications" element={<ApplicationsListPage />} />
          <Route path="/applications/new" element={<ApplicationFormPage />} />
          <Route path="/applications/board" element={<ApplicationsBoardPage />} />
          <Route path="/applications/:id" element={<ApplicationDetailPage />} />
          <Route path="/applications/:id/edit" element={<ApplicationFormPage />} />
          <Route path="/resumes" element={<ResumesListPage />} />
          <Route path="/resumes/new" element={<ResumeFormPage />} />
          <Route path="/resumes/:id" element={<ResumeDetailPage />} />
          <Route path="/resumes/:id/edit" element={<ResumeFormPage />} />
          <Route path="/interviews" element={<InterviewsListPage />} />
          <Route path="/interviews/new" element={<InterviewFormPage />} />
          <Route path="/interviews/:id" element={<InterviewDetailPage />} />
          <Route path="/interviews/:id/edit" element={<InterviewFormPage />} />
          <Route path="/interviews/:id/debrief" element={<InterviewDebriefPage />} />
          <Route path="/stories" element={<StoriesListPage />} />
          <Route path="/stories/new" element={<StoryFormPage />} />
          <Route path="/stories/:id" element={<StoryDetailPage />} />
          <Route path="/stories/:id/edit" element={<StoryFormPage />} />
          <Route path="/analytics" element={<AnalyticsPage />} />
          <Route path="/recommendations" element={<RecommendationsPage />} />
          <Route path="/notifications" element={<NotificationsPage />} />
          <Route path="/prep" element={<PrepPage />} />
          <Route path="/prep/questions" element={<QuestionBankPage />} />
          <Route path="/prep/mock-interview" element={<MockInterviewPage />} />
          <Route path="/privacy" element={<PrivacyPage />} />
          <Route path="/privacy/federated-learning" element={<FederatedLearningDemoPage />} />
          <Route path="/contacts" element={<ContactsPage />} />
          <Route path="/companies" element={<CompaniesPage />} />
          <Route path="/companies/:id" element={<CompanyDetailPage />} />
          <Route path="/offers" element={<OffersPage />} />
          <Route path="/goals" element={<GoalsPage />} />
          <Route path="/directory" element={<DirectoryPage />} />
          <Route path="/directory/:slug" element={<DirectoryProfilePage />} />
          <Route path="/profile" element={<AccountPage />} />
        </Route>
      </Route>
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}

export default App
