CREATE TABLE workspace_todos (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    creator_id uuid NOT NULL REFERENCES app_users(id),
    title varchar(250) NOT NULL CHECK(length(btrim(title))>0),
    notes varchar(4000),
    due_on date,
    completed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE workspace_todo_assignees (
    todo_id uuid NOT NULL REFERENCES workspace_todos(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES app_users(id),
    PRIMARY KEY(todo_id,user_id)
);

CREATE INDEX workspace_todos_creator ON workspace_todos(creator_id);
CREATE INDEX workspace_todo_assignees_user ON workspace_todo_assignees(user_id,todo_id);
