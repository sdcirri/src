import FormPage from '@/components/FormPage.tsx';
import { useSession } from '@/session/useSession.ts';
import { ApiError } from '@/api/types.ts';

function ResumeRegistrationPage() {
    const { resumeRegistration } = useSession();

    async function onSubmit(data: FormData) {
        try {
            await resumeRegistration(String(data.get('password') ?? ''));
            return null;
        } catch (err) {
            return err instanceof ApiError && err.status === 403
                ? 'Wrong password'
                : 'Unable to complete registration';
        }
    }

    return (
        <FormPage title='Complete registration' onSubmit={onSubmit}>
            {pending => <>
                <p>Registration interrupted, please provide your password to continue</p>
                <label htmlFor='password'>Password</label>
                <input id='password' type='password' name='password' placeholder='Password' />
                <button type='submit' disabled={pending}>Finalize registration</button>
            </>}
        </FormPage>
    )
}

export default ResumeRegistrationPage
