import { Button, List, Typography } from 'antd';
import { placeholder } from '../schemas';

interface VariableListProps {
  variables: readonly string[];
  /** Puts the variable's placeholder at the caret of the field that last had focus. */
  onInsert: (variable: string) => void;
}

/** The read-only variables the code fills in for this template, each with an Insert button. */
export function VariableList({ variables, onInsert }: VariableListProps) {
  return (
    <section aria-labelledby="email-template-variables">
      <Typography.Title level={4} id="email-template-variables">
        Variables
      </Typography.Title>
      <Typography.Paragraph type="secondary">
        Insert puts the placeholder at the caret of the field you last worked in.
      </Typography.Paragraph>
      {variables.length === 0 ? (
        <Typography.Paragraph>This template has no variables.</Typography.Paragraph>
      ) : (
        <List
          size="small"
          dataSource={[...variables]}
          renderItem={(variable) => (
            <List.Item
              actions={[
                <Button key="insert" size="small" aria-label={`Insert ${variable}`} onClick={() => onInsert(variable)}>
                  Insert
                </Button>,
              ]}
            >
              <Typography.Text code>{placeholder(variable)}</Typography.Text>
            </List.Item>
          )}
        />
      )}
    </section>
  );
}
