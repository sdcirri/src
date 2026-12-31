import { Link, useNavigate } from 'react-router';

import FormPage from '@/components/FormPage.tsx';
import { useSession } from '@/session/useSession.ts';
import { ApiError } from '@/api/types.ts';

function LoginPage() {
    const navigate = useNavigate();
    const { signIn } = useSession();

    async function onSubmit(data: FormData) {
        const username = String(data.get('username') ?? '');
        const password = String(data.get('password') ?? '');

        if (username.length < 3 || username.length > 255 || password.length < 8 || password.length > 255)
            return 'Username or password is wrong';

        try {
            await signIn(username, password);
        } catch (err) {
            return err instanceof ApiError && err.status === 401
                ? 'Username or password is wrong'
                : 'Login failed';
        }
        navigate('/', { replace: true });
        return null;
    }

    return (
        <FormPage title='Login' onSubmit={onSubmit}>
            {pending => <>
                <label htmlFor='username'>Username</label>
                <input id='username' type='text' name='username' placeholder='Username' required />
                <label htmlFor='password'>Password</label>
                <input id='password' type='password' name='password' placeholder='Password' required />
                <button type='submit' disabled={pending}>Login</button>
                <Link to='/register'>New here? Register!</Link>
            </>}
        </FormPage>
    )
}

export default LoginPage
