import FormPage from '@/components/FormPage.tsx';

import { useSession } from '@/session/useSession.ts';

import { ApiError } from '@/api/types.ts';

function UnlockPage() {
    const { unlock } = useSession();

    async function onSubmit(data: FormData) {
        try {
            await unlock(String(data.get('password') ?? ''));
            return null;
        } catch (err) {
            if ((err instanceof Error && err.name === 'OperationError') ||
                (err instanceof ApiError && err.status === 403))
                return 'Wrong password';
            return 'Unable to unlock the application';
        }
    }

    return (
        <FormPage title='Locked' onSubmit={onSubmit}>
            {pending => <>
                <p>The app is locked, please provide your password to continue</p>
                <label htmlFor='password'>Password</label>
                <input id='password' type='password' name='password' placeholder='Password' />
                <button type='submit' disabled={pending}>Unlock</button>
            </>}
        </FormPage>
    )
}

export default UnlockPage
