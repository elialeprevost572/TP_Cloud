-- Rôles administrateur et éditeur (cahier des charges §3.3)
alter table workspace_members drop constraint workspace_members_role_check;
alter table workspace_members add constraint workspace_members_role_check check (role in ('OWNER','ADMIN','AUTHOR','EDITOR','READER'));
