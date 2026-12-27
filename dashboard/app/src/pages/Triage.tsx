import { useCallback, useState } from 'react';
import { TriageSessionManager } from '../components/triage/TriageSessionManager';
import { TriagePreparation } from '../components/triage/TriagePreparation';
import { TriageDecisionMaker } from '../components/triage/TriageDecisionMaker';
import { TriageSessionReview } from '../components/triage/TriageSessionReview';
import { TriageWorkflowStepper } from '../components/triage/TriageWorkflowStepper';
import { DeleteSessionDialog } from '../components/triage/DeleteSessionDialog';
import {
  useTriageSessions,
  useTriagePreparations,
  useTriageDecisions,
  useCreateTriageSession,
  useDeleteTriageSession,
  useUpdateSessionStatus,
  useCreateTriagePreparation,
  useDeleteTriagePreparation,
  useCreateTriageDecision
} from '../hooks/useTriageData';
import { useUser } from '../contexts/UserContext';
import { TriageSession, Vulnerability } from '../types';
import { AlertCircle, CheckCircle2 } from 'lucide-react';

export function Triage() {
  const { displayName } = useUser();
  const [currentSession, setCurrentSession] = useState<TriageSession | null>(null);
  const [prepLead] = useState(displayName);
  const [prepMaximized, setPrepMaximized] = useState(false);
  const [sessionToDelete, setSessionToDelete] = useState<TriageSession | null>(null);

  const { data: sessions, isLoading: sessionsLoading } = useTriageSessions();
  const { data: preparations, isLoading: preparationsLoading } = useTriagePreparations(
    currentSession?.id,
    !!currentSession && ['PREPARING', 'ACTIVE', 'COMPLETED'].includes(currentSession.status)
  );
  const { data: decisions, isLoading: decisionsLoading } = useTriageDecisions(currentSession?.id);

  const createSessionMutation = useCreateTriageSession((session) => {
    setCurrentSession(session);
  });
  const updateSessionStatusMutation = useUpdateSessionStatus(currentSession?.id, (session) => {
    setCurrentSession(session);
  });
  const deleteSessionMutation = useDeleteTriageSession((deletedId) => {
    setSessionToDelete(null);
    if (currentSession?.id === deletedId) {
      setCurrentSession(null);
    }
  });
  const createPreparationMutation = useCreateTriagePreparation();
  const deletePreparationMutation = useDeleteTriagePreparation();
  const createDecisionMutation = useCreateTriageDecision();

  const handleSelectSession = useCallback((session: TriageSession) => {
    setCurrentSession(session);
  }, []);

  const handleCreateSession = useCallback(() => {
    createSessionMutation.mutate({
      session_date: new Date().toISOString(),
      status: 'PREPARING',
      prep_lead: prepLead || 'System',
      prep_notes: '',
      attendees: [],
      notes: ''
    });
  }, [prepLead, createSessionMutation]);

  const handleConfirmDeleteSession = useCallback((session: TriageSession) => {
    deleteSessionMutation.mutate(session.id);
  }, [deleteSessionMutation]);

  const handleCloseDeleteDialog = useCallback(() => {
    setSessionToDelete(null);
    deleteSessionMutation.reset();
  }, [deleteSessionMutation]);

  const handleAddToSession = useCallback((vulnerability: Vulnerability, priority?: string, notes?: string) => {
    if (!currentSession) return;
    createPreparationMutation.mutate({
      session_id: currentSession.id,
      vulnerability_id: vulnerability.id!,
      prep_status: 'pending',
      prep_notes: notes,
      priority_flag: priority,
      prep_by: prepLead || 'System'
    });
  }, [currentSession, prepLead, createPreparationMutation]);

  const handleRemoveFromSession = useCallback((preparationId: number) => {
    deletePreparationMutation.mutate(preparationId);
  }, [deletePreparationMutation]);

  const handleStartSession = useCallback(() => {
    if (!currentSession) return;
    updateSessionStatusMutation.mutate({
      sessionId: currentSession.id,
      status: 'ACTIVE',
      user: prepLead || 'System'
    });
  }, [currentSession, prepLead, updateSessionStatusMutation]);

  const handleCompleteSession = useCallback(() => {
    if (!currentSession) return;
    updateSessionStatusMutation.mutate({
      sessionId: currentSession.id,
      status: 'COMPLETED',
      user: prepLead || 'System'
    });
  }, [currentSession, prepLead, updateSessionStatusMutation]);

  const handleMakeDecision = useCallback((vulnerabilityId: number, decision: any) => {
    if (!currentSession) return;
    createDecisionMutation.mutate({
      session_id: currentSession.id,
      vulnerability_id: vulnerabilityId,
      status: decision.status,
      notes: decision.notes,
      decided_by: prepLead || 'System',
      assigned_to: decision.assigned_to,
      target_date: decision.target_date,
      priority: decision.priority
    });
  }, [currentSession, prepLead, createDecisionMutation]);

  const prepCount = preparations?.length || 0;
  const decCount = decisions?.length || 0;
  const remaining = Math.max(0, prepCount - decCount);

  return (
    <div className="-mx-6 -mt-7 flex" style={{ height: 'calc(100vh - 56px)' }}>
      {!prepMaximized && (
        <TriageSessionManager
          sessions={sessions as any}
          currentSession={currentSession}
          isLoading={sessionsLoading}
          onSelectSession={handleSelectSession}
          onCreateSession={handleCreateSession}
          onDeleteSession={setSessionToDelete}
        />
      )}

      <main className="flex-1 overflow-y-auto px-7 py-6 flex flex-col gap-4">
        {currentSession ? (
          <>
            <div className="flex items-center justify-between">
              <h2 className="font-display text-xl italic text-text-primary">
                Triage Session
              </h2>
              <div className="flex gap-2">
                {currentSession.status === 'PREPARING' && (
                  <button
                    onClick={handleStartSession}
                    className="flex items-center gap-2 px-4 py-2 rounded-lg bg-accent-mint text-bg-primary text-sm font-semibold hover:bg-accent-mint/80 transition-colors"
                  >
                    <CheckCircle2 className="w-4 h-4" />
                    Start Session
                  </button>
                )}
                {currentSession.status === 'ACTIVE' && (
                  <button
                    onClick={handleCompleteSession}
                    className="flex items-center gap-2 px-4 py-2 rounded-lg bg-accent text-white text-sm font-semibold hover:bg-accent-hover transition-colors"
                  >
                    <CheckCircle2 className="w-4 h-4" />
                    Complete Session
                  </button>
                )}
              </div>
            </div>

            <TriageWorkflowStepper
              currentStatus={currentSession.status}
              preparationsCount={prepCount}
              decisionsCount={decCount}
            />

            <div className="grid grid-cols-3 gap-2.5 animate-fade-up delay-2">
              {[
                { label: 'Prepared', value: prepCount, color: 'text-text-primary' },
                { label: 'Decided', value: decCount, color: 'text-accent-mint' },
                { label: 'Remaining', value: remaining, color: 'text-accent' },
              ].map(stat => (
                <div key={stat.label} className="bg-bg-secondary border border-border rounded-2xl px-[18px] py-3.5">
                  <div className="font-mono text-caption tracking-[0.06em] uppercase text-text-tertiary mb-1">{stat.label}</div>
                  <div className={`text-2xl font-semibold leading-none ${stat.color}`}>{stat.value}</div>
                </div>
              ))}
            </div>

            {currentSession.status === 'PREPARING' && (
              <TriagePreparation
                preparations={preparations as any}
                onAddToSession={handleAddToSession}
                onRemoveFromSession={handleRemoveFromSession}
                maximized={prepMaximized}
                onToggleMaximize={() => setPrepMaximized(prev => !prev)}
              />
            )}

            {currentSession.status === 'ACTIVE' && (
              <TriageDecisionMaker
                preparations={preparations as any}
                isLoading={preparationsLoading}
                sessionId={currentSession.id}
                onMakeDecision={handleMakeDecision}
              />
            )}

            {currentSession.status === 'COMPLETED' && (
              <TriageSessionReview
                decisions={decisions as any}
                preparations={preparations as any}
                isLoadingDecisions={decisionsLoading}
                isLoadingPreparations={preparationsLoading}
              />
            )}
          </>
        ) : (
          <div className="flex-1 flex flex-col items-center justify-center">
            <div className="bg-accent/10 rounded-full p-4 mb-4">
              <AlertCircle className="w-10 h-10 text-accent" />
            </div>
            <h3 className="text-lg font-semibold text-text-primary mb-2">No session selected</h3>
            <p className="text-sm text-text-tertiary text-center max-w-md mb-6">
              Select an existing triage session from the panel on the left, or create a new session to start reviewing vulnerabilities.
            </p>
            <div className="flex items-center gap-4 text-sm text-text-tertiary">
              <span className="flex items-center gap-1.5">
                <span className="w-2 h-2 rounded-full bg-warning" /> Preparing
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2 h-2 rounded-full bg-accent" /> Active
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2 h-2 rounded-full bg-success" /> Completed
              </span>
            </div>
          </div>
        )}

      </main>

      <DeleteSessionDialog
        session={sessionToDelete}
        isPending={deleteSessionMutation.isPending}
        error={deleteSessionMutation.error?.message}
        onConfirm={handleConfirmDeleteSession}
        onClose={handleCloseDeleteDialog}
      />
    </div>
  );
}
