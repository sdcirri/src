import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { act } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { ChatDto, ContactCryptoDto, MessageDto, UserDto } from '@/api/types.ts';

type MessageHistoryProps = {
    messages: MessageDto[];
    hasMore: boolean;
    loadingMore: boolean;
    onLoadMore: () => void;
    myPrivateX25519: Uint8Array;
    theirPublicX25519: Uint8Array;
};

const {
    getUserInfo,
    getContactCryptoSpecs,
    getChat,
    sendMessage,
    readMessages,
    fromBase64,
    useSession,
    wsSubscribe,
    unsubscribe,
    messageHistory,
} = vi.hoisted(() => ({
    getUserInfo: vi.fn(),
    getContactCryptoSpecs: vi.fn(),
    getChat: vi.fn(),
    sendMessage: vi.fn(),
    readMessages: vi.fn(),
    fromBase64: vi.fn(),
    useSession: vi.fn(),
    wsSubscribe: vi.fn(),
    unsubscribe: vi.fn(),
    messageHistory: vi.fn(),
}));

vi.mock('@/api/users.ts', () => ({
    getUserInfo,
    getContactCryptoSpecs,
}));

vi.mock('@/api/chat.ts', () => ({
    getChat,
    sendMessage,
    readMessages,
}));

vi.mock('@/crypto/common.ts', () => ({
    fromBase64,
}));

vi.mock('@/session/useSession.ts', () => ({
    useSession,
}));

vi.mock('@/components/MessageHistory.tsx', () => ({
    default: (props: MessageHistoryProps) => {
        messageHistory(props);

        return (
            <div
                aria-label='Message history'
                data-has-more={props.hasMore}
                data-loading-more={props.loadingMore}
            >
                <span data-testid='message-ids'>{props.messages.map(m => m.id).join(',')}</span>
                {props.hasMore && (
                    <button
                        type='button'
                        disabled={props.loadingMore}
                        onClick={props.onLoadMore}
                    >
                        {props.loadingMore ? 'Loading' : 'Load more'}
                    </button>
                )}
            </div>
        );
    },
}));

import ChatBox from '@/components/ChatBox.tsx';

const MY_PRIVATE_KEY = new Uint8Array([1, 2, 3]);
const THEIR_PUBLIC_KEY = new Uint8Array([4, 5, 6]);

const CONTACT: UserDto = {
    id: 'contact-id',
    username: 'alice',
    displayName: 'Alice',
};

const CONTACT_CRYPTO: ContactCryptoDto = {
    publicEd25519: 'AQID',
    publicX25519: 'BAUG',
};

const CHAT: ChatDto = {
    chatId: 'chat-id',
    contactId: CONTACT.id,
    lastMessage: null,
    unreadCount: 0,
};

function message(id: string, timestamp: number, chatId = CHAT.chatId): MessageDto {
    return {
        id,
        senderId: CONTACT.id,
        chatId,
        timestamp,
        data: 'AQID',
        iv: 'BAUG',
        direction: 'INCOMING',
    };
}

const MESSAGE_1 = message('message-1', 1);
const MESSAGE_2 = message('message-2', 2);
const SENT_MESSAGE = message('sent-message', 3);

let wsHandler: ((message: MessageDto) => void) | null;

describe('ChatBox', () => {
    beforeEach(() => {
        getUserInfo.mockReset();
        getContactCryptoSpecs.mockReset();
        getChat.mockReset();
        sendMessage.mockReset();
        readMessages.mockReset();
        fromBase64.mockReset();
        useSession.mockReset();
        wsSubscribe.mockReset();
        unsubscribe.mockReset();
        messageHistory.mockClear();

        wsHandler = null;

        getUserInfo.mockResolvedValue(CONTACT);
        getContactCryptoSpecs.mockResolvedValue(CONTACT_CRYPTO);
        getChat.mockResolvedValue([]);
        readMessages.mockResolvedValue(undefined);
        fromBase64.mockReturnValue(THEIR_PUBLIC_KEY);

        wsSubscribe.mockImplementation((handler: (message: MessageDto) => void) => {
            wsHandler = handler;
            return unsubscribe;
        });

        useSession.mockReturnValue({
            session: {
                keys: {
                    privateX25519: MY_PRIVATE_KEY,
                },
            },
            wsSubscribe,
        });
    });

    it('renders an empty chat when no chat is selected', () => {
        render(<ChatBox chat={null} />);

        expect(getUserInfo).not.toHaveBeenCalled();
        expect(getContactCryptoSpecs).not.toHaveBeenCalled();
        expect(getChat).not.toHaveBeenCalled();
        expect(screen.queryByPlaceholderText('Write something...')).not.toBeInTheDocument();
        expect(screen.queryByLabelText('Message history')).not.toBeInTheDocument();
    });

    it('loads contact, crypto and history', async () => {
        getChat.mockResolvedValueOnce([MESSAGE_2, MESSAGE_1]);

        render(<ChatBox chat={CHAT} />);

        expect(await screen.findByText('Alice')).toBeInTheDocument();
        expect(getUserInfo).toHaveBeenCalledWith(CONTACT.id);
        expect(getContactCryptoSpecs).toHaveBeenCalledWith(CONTACT.id);
        expect(getChat).toHaveBeenCalledWith(CONTACT.id, undefined);
        expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1,message-2');
        expect(fromBase64).toHaveBeenCalledWith(CONTACT_CRYPTO.publicX25519);

        const props = messageHistory.mock.calls.at(-1)![0] as MessageHistoryProps;
        expect(props.myPrivateX25519).toBe(MY_PRIVATE_KEY);
        expect(props.theirPublicX25519).toBe(THEIR_PUBLIC_KEY);
        expect(props.hasMore).toBe(false);
        expect(props.loadingMore).toBe(false);
    });

    it('renders username and profile picture when display name is missing', async () => {
        getUserInfo.mockResolvedValueOnce({
            ...CONTACT,
            displayName: null,
            proPic: 'picture',
        });

        render(<ChatBox chat={CHAT} />);

        expect(await screen.findByText('alice')).toBeInTheDocument();
        expect(document.querySelector('#chat-header img'))
            .toHaveAttribute('src', '/api/users/contact-id/propic');
    });

    it('renders the fallback avatar when profile picture is missing', async () => {
        render(<ChatBox chat={CHAT} />);

        await screen.findByText('Alice');
        const avatar = document.querySelector('#chat-header img')!;
        fireEvent.error(avatar);

        expect(document.querySelector('#chat-header svg')).not.toBeNull();
    });

    it('keeps the chat usable when history loading fails', async () => {
        getChat.mockRejectedValueOnce(new Error('history failed'));

        render(<ChatBox chat={CHAT} />);

        expect(await screen.findByPlaceholderText('Write something...')).toBeInTheDocument();
        expect(screen.getByTestId('message-ids')).toHaveTextContent('');

        const props = messageHistory.mock.calls.at(-1)![0] as MessageHistoryProps;
        expect(props.loadingMore).toBe(false);
        expect(props.hasMore).toBe(false);
    });

    it('filters websocket messages by chat and deduplicates them', async () => {
        render(<ChatBox chat={CHAT} />);

        await screen.findByLabelText('Message history');

        const otherChatMessage = message('other-message', 1, 'other-chat');

        act(() => {
            wsHandler!(otherChatMessage);
            wsHandler!(MESSAGE_1);
            wsHandler!(MESSAGE_1);
        });

        expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1');
    });

    it('merges websocket messages received while history is loading', async () => {
        let resolveHistory!: (messages: MessageDto[]) => void;

        getChat.mockReturnValueOnce(new Promise(resolve => {
            resolveHistory = resolve;
        }));

        render(<ChatBox chat={CHAT} />);

        await waitFor(() => {
            expect(getChat).toHaveBeenCalledOnce();
            expect(wsHandler).not.toBeNull();
        });

        act(() => {
            wsHandler!(MESSAGE_2);
        });

        await act(async () => {
            resolveHistory([MESSAGE_2, MESSAGE_1]);
        });

        await waitFor(() => {
            expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1,message-2');
        });
    });

    it('sends a trimmed message, appends it and clears the draft', async () => {
        sendMessage.mockResolvedValueOnce(SENT_MESSAGE);

        render(<ChatBox chat={CHAT} />);

        const input = await screen.findByPlaceholderText('Write something...');

        fireEvent.change(input, { target: { value: '  hello  ' } });
        fireEvent.click(document.querySelector('#send-button')!);

        await waitFor(() => {
            expect(sendMessage).toHaveBeenCalledWith(
                CONTACT.id,
                'hello',
                { privateX25519: MY_PRIVATE_KEY },
                CONTACT_CRYPTO,
            );
        });

        expect(input).toHaveValue('');
        expect(screen.getByTestId('message-ids')).toHaveTextContent('sent-message');

        act(() => {
            wsHandler!(SENT_MESSAGE);
        });

        expect(screen.getByTestId('message-ids').textContent).toBe('sent-message');
    });

    it('sends on Enter but not on other keys', async () => {
        sendMessage.mockResolvedValueOnce(SENT_MESSAGE);

        render(<ChatBox chat={CHAT} />);

        const input = await screen.findByPlaceholderText('Write something...');

        fireEvent.change(input, { target: { value: 'hello' } });
        fireEvent.keyDown(input, { key: 'Escape' });

        expect(sendMessage).not.toHaveBeenCalled();

        fireEvent.keyDown(input, { key: 'Enter' });

        await waitFor(() => {
            expect(sendMessage).toHaveBeenCalledOnce();
        });
    });

    it('does not send an empty message', async () => {
        render(<ChatBox chat={CHAT} />);

        await screen.findByPlaceholderText('Write something...');

        fireEvent.click(document.querySelector('#send-button')!);

        expect(sendMessage).not.toHaveBeenCalled();
    });

    it('does not send when session keys are unavailable', async () => {
        useSession.mockReturnValue({
            session: { keys: null },
            wsSubscribe,
        });

        render(<ChatBox chat={CHAT} />);

        const input = await screen.findByPlaceholderText('Write something...');

        fireEvent.change(input, { target: { value: 'hello' } });
        fireEvent.click(document.querySelector('#send-button')!);

        expect(sendMessage).not.toHaveBeenCalled();
        expect(screen.queryByLabelText('Message history')).not.toBeInTheDocument();
    });

    it('loads older messages using the oldest message as cursor', async () => {
        const firstPage = Array.from(
            { length: 30 },
            (_, i) => message(`message-${30 - i}`, 30 - i),
        );
        const older = message('older-message', 0);

        getChat
            .mockResolvedValueOnce(firstPage)
            .mockResolvedValueOnce([older]);

        render(<ChatBox chat={CHAT} />);

        const loadMore = await screen.findByRole('button', { name: 'Load more' });

        expect(screen.getByTestId('message-ids').textContent)
            .toBe(Array.from({ length: 30 }, (_, i) => `message-${i + 1}`).join(','));

        fireEvent.click(loadMore);

        await waitFor(() => {
            expect(getChat).toHaveBeenNthCalledWith(2, CONTACT.id, 'message-1');
        });

        await waitFor(() => {
            expect(screen.getByTestId('message-ids').textContent)
                .toBe(`older-message,${Array.from({ length: 30 }, (_, i) => `message-${i + 1}`).join(',')}`);
        });

        expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
    });

    it('unsubscribes and subscribes again when the selected chat changes', async () => {
        const otherContact: UserDto = {
            ...CONTACT,
            id: 'other-contact',
            username: 'bob',
            displayName: 'Bob',
        };

        getUserInfo
            .mockResolvedValueOnce(CONTACT)
            .mockResolvedValueOnce(otherContact);

        const { rerender } = render(<ChatBox chat={CHAT} />);

        await screen.findByText('Alice');
        rerender(<ChatBox chat={CHAT} />);
        // subscribed on mount, then again once the contact is known
        expect(wsSubscribe).toHaveBeenCalledTimes(2);
        expect(unsubscribe).toHaveBeenCalledOnce();

        const otherChat: ChatDto = {
            chatId: 'other-chat',
            contactId: otherContact.id,
            lastMessage: null,
            unreadCount: 0,
        };

        rerender(<ChatBox chat={otherChat} />);

        await screen.findByText('Bob');
        rerender(<ChatBox chat={otherChat} />);

        // chat change and contact change both resubscribe
        expect(wsSubscribe).toHaveBeenCalledTimes(4);
        expect(unsubscribe).toHaveBeenCalledTimes(3);

        act(() => {
            wsHandler!(message('alice-message', 5));
            wsHandler!(message('bob-message', 6, 'other-chat'));
        });

        expect(screen.getByTestId('message-ids')).toHaveTextContent('bob-message');
        expect(screen.getByTestId('message-ids')).not.toHaveTextContent('alice-message');
        expect(readMessages).toHaveBeenCalledExactlyOnceWith(otherContact.id, 'bob-message');
    });

    it('does not apply a completed load after unmount', async () => {
        let resolveHistory!: (messages: MessageDto[]) => void;

        getChat.mockReturnValueOnce(new Promise(resolve => {
            resolveHistory = resolve;
        }));

        const { unmount } = render(<ChatBox chat={CHAT} />);

        await waitFor(() => {
            expect(getChat).toHaveBeenCalledOnce();
        });

        unmount();

        await act(async () => {
            resolveHistory([MESSAGE_1]);
        });

        expect(messageHistory).not.toHaveBeenCalled();
    });

    it('does not load more when there are no messages', async () => {
        render(<ChatBox chat={CHAT} />);

        await screen.findByLabelText('Message history');

        const props = messageHistory.mock.calls.at(-1)![0] as MessageHistoryProps;

        act(() => {
            props.onLoadMore();
        });

        expect(getChat).toHaveBeenCalledOnce();
    });

    it('does not load more while another page is loading', async () => {
        const firstPage = Array.from(
            { length: 30 },
            (_, i) => message(`message-${30 - i}`, 30 - i),
        );

        let resolveOlder!: (messages: MessageDto[]) => void;

        getChat
            .mockResolvedValueOnce(firstPage)
            .mockReturnValueOnce(new Promise(resolve => {
                resolveOlder = resolve;
            }));

        render(<ChatBox chat={CHAT} />);

        fireEvent.click(await screen.findByRole('button', { name: 'Load more' }));

        await waitFor(() => {
            const props = messageHistory.mock.calls.at(-1)![0] as MessageHistoryProps;
            expect(props.loadingMore).toBe(true);
        });

        const props = messageHistory.mock.calls.at(-1)![0] as MessageHistoryProps;

        act(() => {
            props.onLoadMore();
        });

        expect(getChat).toHaveBeenCalledTimes(2);

        await act(async () => {
            resolveOlder([]);
        });
    });

    describe('read status', () => {
        // The websocket subscription is renewed in a passive effect once the contact
        // is loaded, which may still be pending: re-committing flushes it.
        async function renderWithLoadedContact() {
            const view = render(<ChatBox chat={CHAT} />);
            await screen.findByText('Alice');
            view.rerender(<ChatBox chat={CHAT} />);
            return view;
        }

        it('marks the loaded history as read starting from the oldest message of the page', async () => {
            getChat.mockResolvedValueOnce([MESSAGE_2, MESSAGE_1]);

            render(<ChatBox chat={CHAT} />);

            await waitFor(() => {
                expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1,message-2');
            });

            expect(readMessages).toHaveBeenCalledExactlyOnceWith(CONTACT.id, MESSAGE_1.id);
        });

        it('does not mark anything as read when the history is empty', async () => {
            render(<ChatBox chat={CHAT} />);

            await screen.findByLabelText('Message history');

            expect(readMessages).not.toHaveBeenCalled();
        });

        it('does not mark history as read for a chat that does not exist yet', async () => {
            getChat.mockResolvedValueOnce([MESSAGE_1]);

            render(<ChatBox chat={{ ...CHAT, chatId: '' }} />);

            await waitFor(() => {
                expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1');
            });

            expect(readMessages).not.toHaveBeenCalled();
        });

        it('reloads and marks history as read once a new chat gets persisted', async () => {
            getChat
                .mockResolvedValueOnce([MESSAGE_1])
                .mockResolvedValueOnce([MESSAGE_2, MESSAGE_1]);

            const { rerender } = render(<ChatBox chat={{ ...CHAT, chatId: '' }} />);

            await waitFor(() => {
                expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1');
            });
            expect(readMessages).not.toHaveBeenCalled();

            rerender(<ChatBox chat={CHAT} />);

            await waitFor(() => {
                expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1,message-2');
            });

            expect(getChat).toHaveBeenCalledTimes(2);
            expect(getChat).toHaveBeenLastCalledWith(CONTACT.id, undefined);
            expect(readMessages).toHaveBeenCalledExactlyOnceWith(CONTACT.id, MESSAGE_1.id);
        });

        it('marks incoming websocket messages of the open chat as read', async () => {
            await renderWithLoadedContact();

            act(() => {
                wsHandler!(MESSAGE_1);
            });

            expect(readMessages).toHaveBeenCalledExactlyOnceWith(CONTACT.id, MESSAGE_1.id);
        });

        it('does not mark outgoing websocket messages as read', async () => {
            await renderWithLoadedContact();

            act(() => {
                wsHandler!({ ...MESSAGE_1, direction: 'OUTGOING' });
            });

            expect(screen.getByTestId('message-ids')).toHaveTextContent('message-1');
            expect(readMessages).not.toHaveBeenCalled();
        });

        it('does not mark websocket messages of other chats as read', async () => {
            await renderWithLoadedContact();

            act(() => {
                wsHandler!(message('other-message', 1, 'other-chat'));
            });

            expect(readMessages).not.toHaveBeenCalled();
        });

        it('does not mark websocket messages as read before the contact is loaded', async () => {
            let resolveUser!: (user: UserDto) => void;
            getUserInfo.mockReturnValueOnce(new Promise(resolve => {
                resolveUser = resolve;
            }));

            render(<ChatBox chat={CHAT} />);

            await waitFor(() => {
                expect(wsHandler).not.toBeNull();
            });

            act(() => {
                wsHandler!(MESSAGE_1);
            });

            expect(readMessages).not.toHaveBeenCalled();

            await act(async () => {
                resolveUser(CONTACT);
            });

            expect(await screen.findByTestId('message-ids')).toHaveTextContent('message-1');
            expect(readMessages).not.toHaveBeenCalled();
        });
    });
});
