from typing import List, Optional

from pydantic import BaseModel, Field


class FolderItem(BaseModel):
    id: str
    parent_id: Optional[str] = None
    encrypted_name: str
    depth: int = Field(ge=0, le=100)
    created_at: int
    updated_at: int
    deleted: bool = False
    version: int = 1
    base_version: Optional[int] = None


class NoteItem(BaseModel):
    id: str
    folder_id: Optional[str] = None
    encrypted_title: str
    encrypted_content: str
    created_at: int
    updated_at: int
    deleted: bool = False
    version: int = 1
    base_version: Optional[int] = None


class BackupItem(BaseModel):
    id: str
    note_id: str
    encrypted_title: str
    encrypted_content: str
    created_at: int
    deleted: bool = False


class AttachmentItem(BaseModel):
    id: str
    note_id: str
    mime_type: str
    encrypted_file_name: str
    encrypted_data_b64: str = ""
    created_at: int
    deleted: bool = False


class SyncPullResponse(BaseModel):
    server_time: int
    sync_cursor: int
    folders: List[FolderItem]
    notes: List[NoteItem]
    backups: List[BackupItem]
    attachments: List[AttachmentItem] = Field(default_factory=list)


class SyncPushRequest(BaseModel):
    folders: List[FolderItem] = Field(default_factory=list)
    notes: List[NoteItem] = Field(default_factory=list)
    backups: List[BackupItem] = Field(default_factory=list)
    attachments: List[AttachmentItem] = Field(default_factory=list)


class NoteConflict(BaseModel):
    note_id: str
    server_note: NoteItem


class FolderConflict(BaseModel):
    folder_id: str
    server_folder: FolderItem


class SyncPushResponse(BaseModel):
    server_time: int
    applied_folders: List[dict]
    applied_notes: List[dict]
    applied_backups: List[str]
    applied_attachments: List[str] = Field(default_factory=list)
    conflicts: List[NoteConflict]
    folder_conflicts: List[FolderConflict] = Field(default_factory=list)


# --- v2 Models ---


class RegisterRequest(BaseModel):
    email: str
    password: str


class VerifyEmailRequest(BaseModel):
    email: str
    code: str


class ResendCodeRequest(BaseModel):
    email: str


class LoginRequest(BaseModel):
    email: str
    password: str
    device_name: str = "Kapsula Device"


class PasswordResetRequest(BaseModel):
    email: str


class PasswordResetConfirmRequest(BaseModel):
    email: str
    code: str
    new_password: str


class AttachmentMetaItem(BaseModel):
    id: str
    note_id: str
    mime_type: str
    encrypted_file_name: str
    size_bytes: int = 0
    created_at: int
    deleted: bool = False


class SyncV2PullResponse(BaseModel):
    folders: List[FolderItem]
    notes: List[NoteItem]
    backups: List[BackupItem]
    attachments: List[AttachmentMetaItem]
    next_cursor: int
    has_more: bool
    server_time: int


class SyncV2PushRequest(BaseModel):
    folders: List[FolderItem] = Field(default_factory=list)
    notes: List[NoteItem] = Field(default_factory=list)
    backups: List[BackupItem] = Field(default_factory=list)
    attachments: List[AttachmentMetaItem] = Field(default_factory=list)


class PushTokenRequest(BaseModel):
    token: str = Field(min_length=1, max_length=4096)
