import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AlarmClockIcon, CheckCircle2Icon, CircleIcon, LibraryIcon, ListTodoIcon, PencilLineIcon, PlusIcon, TargetIcon, TimerIcon, Trash2Icon } from 'lucide-react'
import { format, isBefore, parseISO, startOfDay } from 'date-fns'
import {
  createPreparationTask,
  deletePreparationTask,
  getPreparationProgress,
  listPreparationTasks,
  listTopics,
  updatePreparationTask,
  type PreparationTask,
  type TopicMasteryView,
} from '@/lib/prep-api'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { ReviewTodayCard } from '@/components/prep/ReviewTodayCard'
import { CategoryProgressBar } from '@/components/prep/CategoryProgressBar'
import { TopicGrid } from '@/components/prep/TopicGrid'
import { EmptyState } from '@/components/shared/EmptyState'
import { FormField } from '@/components/shared/Form'
import { PageHeader } from '@/components/shared/PageHeader'
import { ErrorState, LoadingCards, LoadingRows } from '@/components/shared/QueryStates'
import { SectionCard } from '@/components/shared/SectionCard'
import { StatGrid, StatTile } from '@/components/shared/StatTile'
import { Ascent, type AscentStage } from '@/components/board/Ascent'
import { READINESS_LABELS, readinessLevel, type ReadinessLevel } from '@/lib/readiness'
import type { LineColour } from '@/lib/stage-lines'
import { ToneBadge } from '@/components/shared/ToneBadge'
import { cn } from '@/lib/utils'

export function PrepPage() {
  const queryClient = useQueryClient()

  const progressQuery = useQuery({ queryKey: ['preparation-progress'], queryFn: getPreparationProgress })
  const tasksQuery = useQuery({ queryKey: ['preparation-tasks'], queryFn: listPreparationTasks })
  const topicsQuery = useQuery({ queryKey: ['topics'], queryFn: listTopics })

  const [selectedTopic, setSelectedTopic] = useState<TopicMasteryView | null>(null)
  const [taskDialogOpen, setTaskDialogOpen] = useState(false)
  const [newTaskTitle, setNewTaskTitle] = useState('')
  const [newTaskTopicId, setNewTaskTopicId] = useState('')
  const [newTaskDueDate, setNewTaskDueDate] = useState('')

  const createMutation = useMutation({
    mutationFn: () =>
      createPreparationTask({
        topic_id: newTaskTopicId,
        title: newTaskTitle,
        due_date: newTaskDueDate || undefined,
      }),
    onSuccess: () => {
      setNewTaskTitle('')
      setNewTaskTopicId('')
      setNewTaskDueDate('')
      setTaskDialogOpen(false)
      queryClient.invalidateQueries({ queryKey: ['preparation-tasks'] })
      queryClient.invalidateQueries({ queryKey: ['preparation-progress'] })
    },
  })

  const toggleMutation = useMutation({
    mutationFn: (task: PreparationTask) =>
      updatePreparationTask(task.id, { status: task.status === 'completed' ? 'open' : 'completed' }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['preparation-tasks'] })
      queryClient.invalidateQueries({ queryKey: ['preparation-progress'] })
    },
  })

  const deleteMutation = useMutation({
    mutationFn: (id: string) => deletePreparationTask(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['preparation-tasks'] })
      queryClient.invalidateQueries({ queryKey: ['preparation-progress'] })
    },
  })

  function handleCreateTask(event: FormEvent) {
    event.preventDefault()
    if (!newTaskTitle.trim() || !newTaskTopicId) {
      return
    }
    createMutation.mutate()
  }

  const tasks = tasksQuery.data ?? []
  const todayStart = startOfDay(new Date())
  const isTaskOverdue = (task: PreparationTask) =>
    task.status === 'open' && task.due_date !== null && isBefore(parseISO(task.due_date), todayStart)
  const completed = tasks.filter((task) => task.status === 'completed').length
  const overdue = tasks.filter(isTaskOverdue).length
  const topics = progressQuery.data?.topics ?? []
  const strongTopics = topics.filter((topic) => topic.sufficient_evidence && topic.mastery_score >= 0.7).length

  return (
    <div className="space-y-6">
      <PageHeader
        title="Interview Prep"
        description="Practice tracking and topic mastery that fades over time, just like real skill does."
        actions={
          <>
            <Button asChild variant="outline">
              <Link to="/prep/mock-interview">
                <TimerIcon aria-hidden />
                Mock interview
              </Link>
            </Button>
            <Button asChild>
              <Link to="/prep/questions">
                <LibraryIcon aria-hidden />
                Question bank
              </Link>
            </Button>
          </>
        }
      />

      <StatGrid>
        <StatTile label="Tasks done" icon={CheckCircle2Icon} tone="success" value={tasksQuery.data ? completed : null} loading={tasksQuery.isLoading} hint={`of ${tasks.length} in your plan`} />
        <StatTile label="Open tasks" icon={ListTodoIcon} value={tasksQuery.data ? tasks.length - completed : null} loading={tasksQuery.isLoading} hint="Still to practise" />
        <StatTile
          label="Overdue"
          icon={AlarmClockIcon}
          tone="warning"
          value={tasksQuery.data ? overdue : null}
          loading={tasksQuery.isLoading}
          hint={overdue > 0 ? 'Past their due date' : 'Nothing slipping'}
        />
        <StatTile label="Strong topics" icon={TargetIcon} tone="info" value={progressQuery.data ? strongTopics : null} loading={progressQuery.isLoading} hint={`of ${topics.length} tracked topics`} />
      </StatGrid>

      {progressQuery.data && topics.length > 0 && (
        <section aria-labelledby="readiness-heading" className="rounded-md border bg-card px-4 pt-5 pb-4 sm:px-6">
          <div className="mb-5 flex flex-wrap items-end justify-between gap-x-6 gap-y-1 border-b-2 border-rule pb-3">
            <h2 id="readiness-heading" className="text-display text-2xl">
              Readiness
            </h2>
            <p className="text-sm text-muted-foreground">How many of your {topics.length} topics sit at each level. Practice moves a topic up a step.</p>
          </div>
          <Ascent stages={readinessStages(topics)} />
        </section>
      )}

      <div>
        <ReviewTodayCard limit={20} />
      </div>

      <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_minmax(0,1.3fr)]">
        <SectionCard title="Progress by category" description="Task completion, with average mastery alongside.">
          {progressQuery.isLoading && <LoadingCards count={3} label="Loading progress" className="[&>*]:p-3" />}
          {progressQuery.isError && <ErrorState title="Couldn't load progress" error={progressQuery.error} onRetry={() => progressQuery.refetch()} />}
          {progressQuery.data && (
            <div className="space-y-5">
              {progressQuery.data.categories.map((category) => (
                <CategoryProgressBar key={category.category} progress={category} />
              ))}
            </div>
          )}
        </SectionCard>

        <div data-guide="tasks">
        <SectionCard
          title="Preparation tasks"
          description="Turn a weak topic into a scheduled task."
          action={
            <Button size="sm" onClick={() => setTaskDialogOpen(true)}>
              <PlusIcon aria-hidden />
              Add task
            </Button>
          }
        >
          <div className="space-y-4">
            {tasksQuery.isLoading && <LoadingRows rows={3} label="Loading tasks" />}
            {tasksQuery.isError && <ErrorState title="Couldn't load your tasks" error={tasksQuery.error} onRetry={() => tasksQuery.refetch()} />}
            {tasksQuery.data && tasksQuery.data.length === 0 && (
              <EmptyState
                compact
                icon={PencilLineIcon}
                title="No preparation tasks yet"
                description="Turn a weak topic into a scheduled task."
                action={
                  <Button onClick={() => setTaskDialogOpen(true)}>
                    <PlusIcon aria-hidden />
                    Add your first task
                  </Button>
                }
              />
            )}
            {tasksQuery.data && tasksQuery.data.length > 0 && (
              <ul className="divide-y max-h-80 overflow-y-auto rounded-lg border">
                {tasksQuery.data.map((task) => {
                  const isOverdue = isTaskOverdue(task)
                  const done = task.status === 'completed'
                  return (
                    <li key={task.id} className="group/task flex items-center justify-between gap-3 px-3 py-2.5 transition-colors hover:bg-accent/40">
                      <div className="flex min-w-0 items-center gap-3">
                        <button
                          type="button"
                          aria-label={done ? 'Mark as open' : 'Mark as completed'}
                          onClick={() => toggleMutation.mutate(task)}
                          className="rounded-full text-muted-foreground transition-[color,transform] duration-150 hover:text-primary active:scale-90"
                        >
                          {done ? <CheckCircle2Icon className="size-5 text-success" /> : <CircleIcon className="size-5" />}
                        </button>
                        <div className="min-w-0">
                          <p className={cn('truncate text-sm', done && 'text-muted-foreground line-through')}>{task.title}</p>
                          <p className="truncate text-xs text-muted-foreground">
                            {task.topic_name}
                            {task.due_date && ` · Due ${format(new Date(task.due_date), 'MMM d, yyyy')}`}
                          </p>
                        </div>
                        {isOverdue && <ToneBadge tone="danger">Overdue</ToneBadge>}
                      </div>
                      <Button
                        variant="ghost"
                        size="icon-sm"
                        aria-label="Delete task"
                        onClick={() => deleteMutation.mutate(task.id)}
                        className="text-muted-foreground hover:text-destructive sm:opacity-0 sm:group-hover/task:opacity-100 sm:focus-visible:opacity-100"
                      >
                        <Trash2Icon aria-hidden />
                      </Button>
                    </li>
                  )
                })}
              </ul>
            )}
          </div>
        </SectionCard>
        </div>
      </div>

      <div>
      <SectionCard title="Topic mastery" description="Select a topic to see how much evidence it rests on, then practise it.">
        {selectedTopic && (
          <p className="mb-4 flex flex-wrap items-center gap-x-2 rounded-lg bg-surface-2/60 px-3 py-2 text-sm text-muted-foreground">
            <span>
              <span className="font-medium text-foreground">{selectedTopic.topic_name}</span>: {selectedTopic.observation_count} observation
              {selectedTopic.observation_count === 1 ? '' : 's'} so far.
            </span>
            <Link to={`/prep/questions?topic_id=${selectedTopic.topic_id}`} className="font-medium text-primary underline-offset-4 hover:underline">
              Practice this topic
            </Link>
          </p>
        )}
        {progressQuery.isLoading && <Skeleton className="h-40 w-full rounded-lg" />}
        {progressQuery.data && <TopicGrid topics={progressQuery.data.topics} selectedTopicId={selectedTopic?.topic_id} onSelectTopic={setSelectedTopic} />}
      </SectionCard>
      </div>

      <Dialog open={taskDialogOpen} onOpenChange={setTaskDialogOpen}>
        <DialogContent>
          <form onSubmit={handleCreateTask} className="space-y-4">
            <DialogHeader>
              <DialogTitle>Add preparation task</DialogTitle>
              <DialogDescription>Schedule practice for a topic you want to strengthen.</DialogDescription>
            </DialogHeader>
            <FormField id="new-task-title" label="Task">
              <Input
                id="new-task-title"
                placeholder="e.g. Practice 10 array problems"
                value={newTaskTitle}
                onChange={(event) => setNewTaskTitle(event.target.value)}
                required
              />
            </FormField>
            <FormField id="new-task-topic" label="Topic">
              <Select value={newTaskTopicId} onValueChange={setNewTaskTopicId}>
                <SelectTrigger id="new-task-topic" className="w-full">
                  <SelectValue placeholder="Choose a topic" />
                </SelectTrigger>
                <SelectContent>
                  {(topicsQuery.data ?? []).map((topic) => (
                    <SelectItem key={topic.id} value={topic.id}>
                      {topic.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </FormField>
            <FormField id="new-task-due-date" label="Due date (optional)">
              <Input
                id="new-task-due-date"
                type="date"
                value={newTaskDueDate}
                onChange={(event) => setNewTaskDueDate(event.target.value)}
              />
            </FormField>
            <DialogFooter>
              <Button type="button" variant="outline" onClick={() => setTaskDialogOpen(false)}>
                Cancel
              </Button>
              <Button type="submit" disabled={createMutation.isPending || !newTaskTitle.trim() || !newTaskTopicId}>
                <PlusIcon aria-hidden />
                {createMutation.isPending ? 'Adding...' : 'Add task'}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>
    </div>
  )
}

const READINESS_LINES: Record<ReadinessLevel, LineColour> = { 0: 'saved', 1: 'applied', 2: 'interview', 3: 'offer' }

function readinessStages(topics: { mastery_score: number; sufficient_evidence: boolean }[]): AscentStage[] {
  return ([0, 1, 2, 3] as const).map((level) => ({
    key: String(level),
    label: READINESS_LABELS[level],
    count: topics.filter((topic) => readinessLevel(topic.mastery_score, topic.sufficient_evidence) === level).length,
    line: READINESS_LINES[level],
  }))
}
