import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { TrailingSlashRoute } from './TrailingSlashRoute';

function Where() {
  const { pathname, search, hash } = useLocation();
  return <p>at {pathname + search + hash}</p>;
}

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route
          path="about"
          element={
            <TrailingSlashRoute>
              <Where />
            </TrailingSlashRoute>
          }
        />
      </Routes>
    </MemoryRouter>,
  );
}

describe('TrailingSlashRoute', () => {
  it('replaces the path with its slash form when the slash is missing, keeping query and fragment', () => {
    renderAt('/about?ref=x#team');
    expect(screen.getByText('at /about/?ref=x#team')).toBeInTheDocument();
  });

  it('renders the page when the path already ends with a slash', () => {
    renderAt('/about/');
    expect(screen.getByText('at /about/')).toBeInTheDocument();
  });
});
