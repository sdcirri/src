import { createContext } from 'react';

import type { MessageDto, UserDto } from '@/api/types.ts';

import type { Session } from './types.ts';

export const SessionContext = createContext<{
    session: Session;
    signIn: (username: string, password: string) => Promise<void>;
    signUp: (username: string, displayName: string | null, password: string) => Promise<void>;
    unlock: (password: string) => Promise<void>;
    signOut: () => Promise<void>;
    updateUser: (user: UserDto) => void;
    resumeRegistration: (password: string) => Promise<void>;
    wsSubscribe: (listener: (message: MessageDto) => void) => () => void;
    retryBootstrap: () => Promise<void>;
    updatePassword: (password: string, passwordConfirm: string) => Promise<void>;
} | null>(null);
