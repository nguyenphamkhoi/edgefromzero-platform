import { Card, Col, Row, Statistic } from 'antd';
import { fixed, money, percent, rValue } from '../format';
import type { Analytics } from '../types';

/** The scalar figures the tiles read: JRN-10's Analytics, also a Weekly review's figures (JRN-11). */
export type KpiFigures = Omit<
  Analytics,
  'bySetup' | 'byMistake' | 'byInstrument' | 'byWeekday' | 'byHour' | 'equityCurveR'
>;

interface Tile {
  title: string;
  value: string;
  hint?: string;
}

function tiles(a: KpiFigures): Tile[] {
  const mixed = a.mixedCurrencies;
  return [
    {
      title: 'Trades',
      value: String(a.tradeCount),
      hint: `${a.wins} won · ${a.losses} lost · ${a.breakevens} breakeven`,
    },
    { title: 'Win rate', value: percent(a.winRate), hint: 'Breakevens left out' },
    {
      title: 'Expectancy (R)',
      value: rValue(a.expectancyR),
      hint: a.tradesWithoutR > 0 ? `${a.tradesWithoutR} without R left out` : undefined,
    },
    { title: 'Expectancy (money)', value: money(a.expectancyMoney, a.currency, mixed) },
    { title: 'Net result', value: money(a.netResult, a.currency, mixed) },
    { title: 'Profit factor', value: fixed(a.profitFactor) },
    { title: 'Average win', value: rValue(a.avgWinR) },
    { title: 'Average loss', value: rValue(a.avgLossR) },
    { title: 'Max drawdown (R)', value: rValue(a.maxDrawdownR) },
    { title: 'Max drawdown (money)', value: money(a.maxDrawdownMoney, a.currency, mixed) },
    { title: 'Longest win streak', value: String(a.longestWinStreak) },
    { title: 'Longest loss streak', value: String(a.longestLossStreak) },
  ];
}

/** JRN-10: the headline figures of the filter's closed Trades, one tile each; undefined figures show "—". */
export function KpiTiles({ analytics }: { analytics: KpiFigures }) {
  return (
    <Row gutter={[16, 16]}>
      {tiles(analytics).map((tile) => (
        <Col key={tile.title} xs={12} md={8} xl={6}>
          <Card size="small">
            <Statistic title={tile.title} value={tile.value} formatter={() => tile.value} />
            {tile.hint && <small>{tile.hint}</small>}
          </Card>
        </Col>
      ))}
    </Row>
  );
}
