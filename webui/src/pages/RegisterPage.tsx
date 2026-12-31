import { useNavigate } from 'react-router';

import FormPage from '@/components/FormPage.tsx';
import { useSession } from '@/session/useSession.ts';
import { ApiError } from '@/api/types.ts';

function RegisterPage() {
    const { signUp } = useSession();
    const navigate = useNavigate();

    async function onSubmit(data: FormData) {
        const username = String(data.get('username') ?? '');
        const displayName = String(data.get('displayName') ?? '') || null;
        const password = String(data.get('password') ?? '');
        const passwordConfirm = String(data.get('passwordConfirm') ?? '');

        if (displayName !== null && displayName.length > 255) return 'Bad display name';
        if (!/^[A-Za-z0-9_.-]{3,255}$/.test(username)) return 'Bad username';
        if (password.length < 8 || password.length > 255) return 'Password must be between 8 and 255 characters';
        if (password !== passwordConfirm) return 'Passwords don\'t match';

        try {
            await signUp(username, displayName, password);
        } catch (err) {
            if (err instanceof ApiError && err.status === 409) return 'Username already taken';
            if (err instanceof ApiError && err.status === 400) return 'Password too weak';
            return 'Registration failed';
        }
        navigate('/', { replace: true });
        return null;
    }

    return (
        <FormPage title='Register' onSubmit={onSubmit}>
            {pending => <>
                <label htmlFor='username'>Username</label>
                <input id='username' type='text' name='username' placeholder='Username' required />
                <label htmlFor='displayName'>Display name (optional)</label>
                <input id='displayName' type='text' name='displayName' placeholder='Display name' />
                <label htmlFor='password'>Password</label>
                <input id='password' type='password' name='password' placeholder='Password' required />
                <label htmlFor='passwordConfirm'>Confirm password</label>
                <input id='passwordConfirm' type='password' name='passwordConfirm' placeholder='Confirm password' required />
                <button type='submit' disabled={pending}>Register</button>
            </>}
        </FormPage>
    )
}

export default RegisterPage
