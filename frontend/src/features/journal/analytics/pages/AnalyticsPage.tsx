import { Alert, Card, Col, Empty, Row, Space, Spin, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { BarChart, LineChart } from '../../../../shared/components/SvgChart';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { RuleAlertsPanel } from '../../rules/components/RuleAlertsPanel';
import { useTimeZone } from '../../trades/api';
import { TradeFilters, type TradeFilterValues } from '../../trades/components/TradeFilters';
import { useAnalytics } from '../api';
import { BreakdownTable, MistakeTable } from '../components/BreakdownTables';
import { KpiTiles } from '../components/KpiTiles';
import { toAnalyticsFilter } from '../filter';
import type { Analytics, BreakdownRow } from '../types';

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

function bars(rows: readonly BreakdownRow[], label: (row: BreakdownRow) => string) {
  return rows.map((row) => ({ label: label(row), value: row.totalR ? Number(row.totalR) : 0 }));
}

function Figures({ analytics, timeZone }: { analytics: Analytics; timeZone: string }) {
  if (analytics.tradeCount === 0) {
    return <Empty description="No closed trades match the filter." />;
  }
  return (
    <Space direction="vertical" size="large" style={{ width: '100%' }}>
      <KpiTiles analytics={analytics} />
      <Card size="small" title="Equity curve in R">
        <LineChart
          title="Equity curve: cumulative R after each closed trade"
          valueLabel="Cumulative R"
          axisLabel="Closed trades"
          points={analytics.equityCurveR.map((point, index) => ({
            label: `Trade ${index + 1}, closed ${formatInZone(point.closedAt, timeZone)}`,
            value: Number(point.cumulativeR),
          }))}
        />
      </Card>
      <Row gutter={[16, 16]}>
        <Col xs={24} lg={12}>
          <Card size="small" title={`Total R by weekday (${timeZone})`}>
            <BarChart
              title="Total R by weekday of entry"
              valueLabel="Total R"
              axisLabel="Weekday"
              bars={bars(analytics.byWeekday, (row) => row.label.slice(0, 3))}
            />
          </Card>
        </Col>
        <Col xs={24} lg={12}>
          <Card size="small" title={`Total R by hour (${timeZone})`}>
            <BarChart
              title="Total R by hour of entry"
              valueLabel="Total R"
              axisLabel="Hour"
              bars={bars(analytics.byHour, (row) => row.key)}
            />
          </Card>
        </Col>
      </Row>
      <BreakdownTable
        caption="By setup"
        labelHeader="Setup"
        rows={analytics.bySetup}
        currency={analytics.currency}
        mixedCurrencies={analytics.mixedCurrencies}
      />
      <BreakdownTable
        caption="By instrument"
        labelHeader="Instrument"
        rows={analytics.byInstrument}
        currency={analytics.currency}
        mixedCurrencies={analytics.mixedCurrencies}
      />
      <MistakeTable rows={analytics.byMistake} />
    </Space>
  );
}

/**
 * JRN-10: `/journal/analytics`, how the member's closed Trades of the Trade filter performed: headline tiles, the equity
 * curve in R, weekday and hour charts in the profile's zone, breakdowns by Setup, Instrument and Mistake, and the Rule
 * alerts of the same filter (JRN-13).
 */
export function AnalyticsPage() {
  usePageTitle('Analytics');
  const { timeZone } = useTimeZone();
  const [values, setValues] = useState<TradeFilterValues>({});
  const filter = toAnalyticsFilter(values, timeZone);
  const { data, error, isPending } = useAnalytics(filter);

  return (
    <>
      <Typography.Title level={2}>Analytics</Typography.Title>
      <Typography.Paragraph type="secondary">
        Figures of your closed trades. R figures leave out trades without an initial stop-loss.
      </Typography.Paragraph>
      <TradeFilters value={values} onChange={setValues} multipleAccounts withStatus={false} />
      {error && <Alert type="error" role="alert" showIcon title={problem(error)} style={{ marginBottom: 16 }} />}
      {isPending ? <Spin /> : data && <Figures analytics={data} timeZone={timeZone} />}
      <div style={{ marginTop: 32 }}>
        <RuleAlertsPanel filter={filter} />
      </div>
    </>
  );
}
