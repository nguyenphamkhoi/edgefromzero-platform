import { firstUnreadPath, rowUnreadPath, unreadLabel, unreadPath } from './readTracking';

describe('readTracking', () => {
  it('builds the reply address with its page when a reply and a page are given', () => {
    expect(unreadPath(7, 'position-sizing-rules', 23, 2)).toBe('/forum/t/7/position-sizing-rules?page=2#reply-23');
  });

  it('turns the server page from 0 into the address page from 1 when the header links to the first unread', () => {
    expect(firstUnreadPath(7, 'rules', { number: 41, page: 1 })).toBe('/forum/t/7/rules?page=2#reply-41');
  });

  it('points a row at the reply after the read position when the thread has unread replies', () => {
    expect(rowUnreadPath(7, 'rules', { lastReadNumber: 20, unreadCount: 3 })).toBe('/forum/t/7/rules?page=2#reply-21');
    expect(rowUnreadPath(7, 'rules', { lastReadNumber: 0, unreadCount: 1 })).toBe('/forum/t/7/rules?page=1#reply-1');
  });

  it('gives a row no jump link when it is read, never opened or shown to a guest', () => {
    expect(rowUnreadPath(7, 'rules', { lastReadNumber: 5, unreadCount: 0 })).toBeNull();
    expect(rowUnreadPath(7, 'rules', { lastReadNumber: null, unreadCount: 4 })).toBeNull();
    expect(rowUnreadPath(7, 'rules', undefined)).toBeNull();
  });

  it('labels the unread count when replies are unread', () => {
    expect(unreadLabel(3)).toBe('3 new');
    expect(unreadLabel(1)).toBe('1 new');
    expect(unreadLabel(0)).toBeNull();
  });
});
