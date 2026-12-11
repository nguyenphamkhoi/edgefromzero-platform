import { render, screen } from '@testing-library/react';
import { RuleFlagBadges } from './RuleFlagBadges';

describe('RuleFlagBadges', () => {
  it('renders one badge per rule flag when the trade broke both rules', () => {
    render(<RuleFlagBadges flags={['AFTER_LOSS', 'MAX_PER_DAY']} />);

    expect(screen.getByText('After a loss')).toHaveAttribute('title', 'Entered within your pause after a losing trade');
    expect(screen.getByText('Over the daily limit')).toHaveAttribute(
      'title',
      'Entered after your maximum number of trades that day',
    );
  });

  it('renders nothing when the trade has no known flag', () => {
    const { container } = render(<RuleFlagBadges flags={['SOMETHING_NEW']} />);

    expect(container).toBeEmptyDOMElement();
  });
});
