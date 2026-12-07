export type Stage = 'FEELING' | 'CLARIFY_EMOTION' | 'CAUSES' | 'SOLUTIONS' | 'COMPLETE';

export interface ChatMessage {
  role: 'assistant' | 'user';
  text: string;
}

/** Mirrors the backend SessionView record. Optional fields are omitted by the API when null. */
export interface SessionView {
  id: string;
  stage: Stage;
  prompt: string;
  messages: ChatMessage[];
  candidateEmotions: string[];
  emotion?: string;
  causes: string[];
  solutions: string[];
  crisis: boolean;
  crisisMessage?: string;
  complete: boolean;
  summary?: string;
  disclaimer: string;
}

export interface ApiError {
  code: string;
  message: string;
}

export const MAX_ANSWER_LENGTH = 2000;

export const STEPS: ReadonlyArray<{ stage: Stage; label: string }> = [
  { stage: 'FEELING', label: 'Feeling' },
  { stage: 'CLARIFY_EMOTION', label: 'Name it' },
  { stage: 'CAUSES', label: 'Causes' },
  { stage: 'SOLUTIONS', label: 'Solutions' },
  { stage: 'COMPLETE', label: 'Summary' },
];
