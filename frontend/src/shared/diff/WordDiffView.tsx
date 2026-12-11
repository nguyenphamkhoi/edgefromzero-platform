import { Alert, Col, Row, Typography } from 'antd';
import { useMemo, type CSSProperties } from 'react';
import { WORD_CAP, wordDiff } from './wordDiff';

const INSERTED: CSSProperties = { background: '#d9f7be', textDecoration: 'none' };
const DELETED: CSSProperties = { background: '#ffccc7', textDecoration: 'line-through' };
const TEXT: CSSProperties = { whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' };

interface WordDiffViewProps {
  /** The plain text compared to (empty when there is none: everything is new). */
  oldText: string;
  newText: string;
}

/**
 * ADM-07: the word diff of two plain texts, inserted runs in `<ins>`, deleted runs in `<del>`; above `WORD_CAP` words
 * both texts side by side without marks. Only text nodes are rendered, never HTML built from the diff.
 */
export function WordDiffView({ oldText, newText }: WordDiffViewProps) {
  const diff = useMemo(() => wordDiff(oldText, newText), [oldText, newText]);

  if (diff.mode === 'side-by-side') {
    return (
      <>
        <Alert
          type="info"
          showIcon
          title={`Too long to mark word by word (over ${WORD_CAP.toLocaleString()} words): both versions are shown side by side.`}
          style={{ marginBottom: 8 }}
        />
        <Row gutter={16}>
          <Col xs={24} md={12}>
            <Typography.Text strong>Last published</Typography.Text>
            <div style={TEXT}>{diff.oldText}</div>
          </Col>
          <Col xs={24} md={12}>
            <Typography.Text strong>In review</Typography.Text>
            <div style={TEXT}>{diff.newText}</div>
          </Col>
        </Row>
      </>
    );
  }

  return (
    <div style={TEXT}>
      {diff.parts.map((part, index) => {
        const space = index > 0 ? ' ' : '';
        if (part.kind === 'insert') {
          return (
            <span key={index}>
              {space}
              <ins style={INSERTED}>{part.text}</ins>
            </span>
          );
        }
        if (part.kind === 'delete') {
          return (
            <span key={index}>
              {space}
              <del style={DELETED}>{part.text}</del>
            </span>
          );
        }
        return <span key={index}>{`${space}${part.text}`}</span>;
      })}
    </div>
  );
}
