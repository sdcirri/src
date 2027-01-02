import { fireEvent, render } from '@testing-library/react';
import { describe, expect, it } from 'vitest';

import UserAvatar from '@/components/UserAvatar.tsx';

describe('UserAvatar', () => {
    it('renders the correct avatar URL', () => {
        const { container } = render(<UserAvatar userId='user-1' />);

        expect(container.querySelector('img'))
            .toHaveAttribute('src', '/api/users/user-1/propic');
        expect(container.querySelector('svg')).toBeNull();
    });

    it('renders the fallback icon when the image fails to load', () => {
        const { container } = render(<UserAvatar userId='user-1' />);

        fireEvent.error(container.querySelector('img')!);

        expect(container.querySelector('img')).toBeNull();
        expect(container.querySelector('svg')).not.toBeNull();
    });

    it('updates the avatar URL when the user changes', () => {
        const { container, rerender } = render(<UserAvatar userId='user-1' />);

        rerender(<UserAvatar userId='user-2' />);

        expect(container.querySelector('img'))
            .toHaveAttribute('src', '/api/users/user-2/propic');
    });

    it('changes the avatar URL with the version', () => {
        const { container, rerender } = render(<UserAvatar userId='user-1' version={1} />);
        expect(container.querySelector('img'))
            .toHaveAttribute('src', '/api/users/user-1/propic?v=1');

        rerender(<UserAvatar userId='user-1' version={2} />);

        expect(container.querySelector('img'))
            .toHaveAttribute('src', '/api/users/user-1/propic?v=2');
    });

    it('resets the fallback when mounted for another user', () => {
        const { container, rerender } = render(<UserAvatar key='user-1' userId='user-1' />);

        fireEvent.error(container.querySelector('img')!);
        expect(container.querySelector('svg')).not.toBeNull();

        rerender(<UserAvatar key='user-2' userId='user-2' />);

        expect(container.querySelector('img'))
            .toHaveAttribute('src', '/api/users/user-2/propic');
    });
});
